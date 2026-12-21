package com.example.pocketai.data.network

import com.example.pocketai.domain.tools.OnlineQuery
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal fun lookupError(message: String): Nothing =
    throw AiException(AiError(AiErrorKind.ONLINE_TOOL, detail = message))

internal fun JsonObject.field(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

private fun String.plain(limit: Int) = take(limit)
    .replace(Regex("""[\p{Cc}\p{Cf}\[\]()*_#<>~`\\|]+"""), " ")
    .replace(Regex("""\s+"""), " ").trim()

internal class OnlineClient(client: OkHttpClient) {
    private val http = client.newBuilder()
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun lookup(query: OnlineQuery, readKey: suspend () -> String?): String = try {
        when (query) {
            is OnlineQuery.Hint -> query.message
            is OnlineQuery.Search -> search(query, readKey() ?: lookupError("请先在设置的联网工具中保存 Tavily 搜索密钥。"))
            is OnlineQuery.Weather -> weather(query)
            is OnlineQuery.Rate -> rate(query)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiException) {
        throw e
    } catch (_: InterruptedIOException) {
        lookupError("联网查询超时，请稍后重试。")
    } catch (_: IOException) {
        lookupError("联网查询失败，请检查网络后重试。")
    } catch (_: Exception) {
        lookupError("无法读取联网结果，请检查查询内容后重试。")
    }

    suspend fun request(request: Request): JsonObject = try {
        execute(request)
    } catch (timeout: InterruptedIOException) {
        // Never replay a potentially billable search POST after an ambiguous timeout.
        if (request.method != "GET") throw timeout
        kotlinx.coroutines.delay(350)
        execute(request)
    }

    private suspend fun execute(request: Request): JsonObject = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                continuation.resumeWith(runCatching {
                    response.use {
                        when (it.code) {
                            401, 403, 432 -> lookupError("服务拒绝访问，请检查密钥和服务权限。")
                            429, 433 -> lookupError("请求过于频繁或额度不足，请稍后重试。")
                            404 -> lookupError("未找到对应数据，请检查查询内容。")
                        }
                        if (!it.isSuccessful) lookupError("联网服务暂时不可用，请稍后重试。")
                        val source = requireNotNull(it.body).source()
                        if (source.request(1_048_577)) lookupError("结果过大，请缩小查询范围。")
                        Json.parseToJsonElement(source.readUtf8()).jsonObject
                    }
                })
            }
        })
    }

    private suspend fun search(query: OnlineQuery.Search, key: String): String {
        val body = buildJsonObject {
            put("query", query.keywords)
            put("topic", if (query.news) "news" else "general")
            if (query.news && listOf("今天", "今日").any { it in query.keywords }) put("time_range", "day")
            put("include_answer", true)
            put("include_published_date", true)
            put("max_results", 8)
        }
        val result = request(Request.Builder().url("https://api.tavily.com/search")
            .header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build())
        val summary = result.field("answer")?.plain(900)?.takeIf { it.isNotBlank() }
        val sources = result["results"]?.jsonArray.orEmpty().take(8).mapNotNull { item ->
            val row = item as? JsonObject ?: return@mapNotNull null
            val url = row.field("url")?.toHttpUrlOrNull()
                ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.toString().length <= 2048 }
                ?: return@mapNotNull null
            val link = url.toString().replace("(", "%28").replace(")", "%29")
            val title = row.field("title")?.plain(90).orEmpty().ifBlank { url.host }
            val date = row.field("published_date")?.plain(45) ?: "未提供发布日期"
            val snippet = row.field("content")?.plain(260)
            listOfNotNull("[$title]($link) · $date", snippet).joinToString("  \n")
        }.take(4)
        if (sources.isEmpty()) lookupError("未找到可核对的网页，请换个关键词。")
        return listOfNotNull(summary, "**信息来源** · Tavily", sources.joinToString("\n\n")).joinToString("\n\n")
    }
}
