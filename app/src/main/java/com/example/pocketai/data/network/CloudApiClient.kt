package com.example.pocketai.data.network

import com.example.pocketai.data.network.dto.ApiErrorEnvelope
import com.example.pocketai.data.network.dto.ChatCompletionRequest
import com.example.pocketai.data.network.dto.ChatCompletionResponse
import com.example.pocketai.data.network.dto.ChatRequestMessage
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import java.io.IOException
import java.io.InterruptedIOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource

class CloudApiClient(
    private val client: OkHttpClient,
    private val requireHttps: Boolean = true,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun complete(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: List<ChatMessage>,
    ): String {
        val request = buildRequest(baseUrl, model, apiKey, messages, stream = false)
        val response = try {
            execute(request)
        } catch (error: AiException) {
            throw error
        } catch (error: InterruptedIOException) {
            throw AiException(AiError(AiErrorKind.TIMEOUT), error)
        } catch (error: IOException) {
            throw AiException(AiError(AiErrorKind.NETWORK), error)
        }

        return withContext(Dispatchers.Default) {
            if (!response.isSuccessful) {
                throw response.toAiException(apiKey)
            }
            parseReply(response.body)
        }
    }

    private fun buildRequest(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: List<ChatMessage>,
        stream: Boolean,
    ): Request {
        val endpoint = buildEndpoint(baseUrl)
        val payload = ChatCompletionRequest(
            model = model,
            stream = stream,
            messages = messages.map { message ->
                ChatRequestMessage(
                    role = message.role.toApiRole(),
                    content = message.content,
                )
            },
        )
        val requestBody = json.encodeToString(
            ChatCompletionRequest.serializer(),
            payload,
        ).toRequestBody(JSON_MEDIA_TYPE)
        return try {
            Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", if (stream) "text/event-stream" else "application/json")
                .post(requestBody)
                .build()
        } catch (error: IllegalArgumentException) {
            throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION), error)
        }
    }

    fun stream(
        baseUrl: String,
        model: String,
        apiKey: String,
        messages: List<ChatMessage>,
    ): Flow<String> = callbackFlow {
        val call = client.newCall(buildRequest(baseUrl, model, apiKey, messages, stream = true))
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e.toNetworkError())
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        val body = it.body ?: throw AiException(AiError(AiErrorKind.EMPTY_RESPONSE))
                        if (!it.isSuccessful) {
                            throw HttpResponse(it.code, false, body.string()).toAiException(apiKey)
                        }
                        if (body.contentType()?.subtype == "json") {
                            // Some gateways ignore stream=true and return a single response.
                            trySendBlocking(parseReply(body.string()))
                        } else {
                            readEvents(body.source(), apiKey) { delta ->
                                trySendBlocking(delta).isSuccess
                            }
                        }
                    }
                    close()
                } catch (error: IOException) {
                    close(error.toNetworkError())
                } catch (error: AiException) {
                    close(error)
                } catch (error: Exception) {
                    close(AiException(AiError(AiErrorKind.INVALID_RESPONSE), error))
                }
            }
        })
        awaitClose { call.cancel() }
    }

    private fun IOException.toNetworkError(): AiException {
        val kind = if (this is InterruptedIOException) AiErrorKind.TIMEOUT else AiErrorKind.NETWORK
        return AiException(AiError(kind), this)
    }

    private fun readEvents(source: BufferedSource, apiKey: String, send: (String) -> Boolean) {
        var hasText = false
        var finished = false
        val data = mutableListOf<String>()
        while (true) {
            val line = source.readUtf8Line()
            if (!line.isNullOrEmpty()) {
                if (line.startsWith("data:")) {
                    data += line.substring(5).removePrefix(" ")
                }
                continue
            }
            val event = data.joinToString("\n")
            data.clear()
            if (event.trim() == "[DONE]") {
                finished = true
                break
            }
            if (event.isNotBlank()) {
                val chunk = json.decodeFromString(ChatCompletionResponse.serializer(), event)
                if (chunk.error != null) {
                    throw AiException(
                        AiError(AiErrorKind.API_REJECTED, detail = parseErrorDetail(event, apiKey)),
                    )
                }
                val choice = chunk.choices.firstOrNull()
                if (choice?.finishReason != null) finished = true
                val text = choice?.delta?.content
                if (!text.isNullOrEmpty()) {
                    if (text.isNotBlank()) hasText = true
                    if (!send(text)) return
                }
            }
            if (line == null) break
        }
        // An unexpected EOF must not turn a truncated answer into a completed message.
        if (!finished) throw AiException(AiError(AiErrorKind.INVALID_RESPONSE))
        if (!hasText) throw AiException(AiError(AiErrorKind.EMPTY_RESPONSE))
    }

    private suspend fun execute(request: Request): HttpResponse {
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        if (!continuation.isActive) {
                            response.close()
                            return
                        }
                        try {
                            response.use {
                                val body = it.body?.string().orEmpty()
                                if (continuation.isActive) {
                                    continuation.resume(
                                        HttpResponse(
                                            code = it.code,
                                            isSuccessful = it.isSuccessful,
                                            body = body,
                                        ),
                                    )
                                }
                            }
                        } catch (error: IOException) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(error)
                            }
                        }
                    }
                },
            )
        }
    }

    private fun buildEndpoint(baseUrl: String): HttpUrl {
        val normalized = baseUrl.trim().trimEnd('/')
        if (normalized.isEmpty()) {
            throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
        }
        val url = "$normalized/chat/completions".toHttpUrlOrNull()
            ?: throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
        if (requireHttps && !url.isHttps) {
            throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
        }
        return url
    }

    private fun parseReply(body: String): String {
        val parsed = try {
            json.decodeFromString(ChatCompletionResponse.serializer(), body)
        } catch (error: IllegalArgumentException) {
            throw AiException(AiError(AiErrorKind.INVALID_RESPONSE), error)
        }
        val content = parsed.choices.firstOrNull()?.message?.content?.trim()
        if (content.isNullOrEmpty()) {
            throw AiException(AiError(AiErrorKind.EMPTY_RESPONSE))
        }
        return content
    }

    private fun HttpResponse.toAiException(apiKey: String): AiException {
        val kind = when (code) {
            400 -> AiErrorKind.API_REJECTED
            401, 403 -> AiErrorKind.AUTHENTICATION
            429 -> AiErrorKind.RATE_LIMITED
            in 500..599 -> AiErrorKind.SERVER_ERROR
            else -> AiErrorKind.API_REJECTED
        }
        val detail = if (kind == AiErrorKind.API_REJECTED) {
            parseErrorDetail(body, apiKey)
        } else {
            null
        }
        return AiException(
            AiError(
                kind = kind,
                statusCode = code,
                detail = detail,
            ),
        )
    }

    private fun parseErrorDetail(body: String, apiKey: String): String? {
        val parsed = try {
            json.decodeFromString(ApiErrorEnvelope.serializer(), body)
        } catch (_: IllegalArgumentException) {
            return null
        }
        val message = parsed.error?.message?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val sanitized = if (apiKey.isNotBlank()) {
            message.replace(apiKey, "***")
        } else {
            message
        }
        return sanitized.take(MAX_ERROR_DETAIL_LENGTH)
    }

    private fun ChatRole.toApiRole(): String = when (this) {
        ChatRole.SYSTEM -> "system"
        ChatRole.USER -> "user"
        ChatRole.ASSISTANT -> "assistant"
    }

    private data class HttpResponse(
        val code: Int,
        val isSuccessful: Boolean,
        val body: String,
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val MAX_ERROR_DETAIL_LENGTH = 200
    }
}
