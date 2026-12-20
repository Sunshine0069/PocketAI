package com.example.pocketai.data.network

import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.model.VoiceProfile
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource

internal class SpeechFailure(val reason: VoiceOutputError) : IOException(reason.name)

internal class QwenSpeechClient(
    client: OkHttpClient,
    private val endpoint: String = "https://dashscope.aliyuncs.com/api/v1/services/aigc/multimodal-generation/generation",
) {
    private val http = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    // Read only PCM from the event stream. Never follow temporary audio URLs.
    fun stream(text: String, profile: VoiceProfile, apiKey: String): Flow<ByteArray> = callbackFlow {
        val voice = requireNotNull(profile.cloudVoice)
        require(text.isNotBlank() && text.length <= 600)
        if (apiKey.isBlank()) throw SpeechFailure(VoiceOutputError.CLOUD_KEY)
        val body = buildJsonObject {
            put("model", "qwen3-tts-flash")
            putJsonObject("input") {
                put("voice", voice)
                put("text", text)
                put("language_type", "Chinese")
            }
        }
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("X-DashScope-SSE", "enable")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = http.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(SpeechFailure(VoiceOutputError.CLOUD_NETWORK))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) {
                            val reason = when (it.code) {
                                401, 403 -> VoiceOutputError.CLOUD_KEY
                                429 -> VoiceOutputError.CLOUD_LIMIT
                                else -> VoiceOutputError.CLOUD_FAILED
                            }
                            throw SpeechFailure(reason)
                        }
                        readAudio(requireNotNull(it.body).source()) { pcm ->
                            trySendBlocking(pcm).isSuccess
                        }
                    }
                    close()
                } catch (failure: Exception) {
                    val error = when (failure) {
                        is SpeechFailure -> failure.reason
                        is IOException -> VoiceOutputError.CLOUD_NETWORK
                        else -> VoiceOutputError.CLOUD_FAILED
                    }
                    close(SpeechFailure(error))
                }
            }
        })
        awaitClose { call.cancel() }
    }.buffer(2)

    private fun readAudio(source: BufferedSource, send: (ByteArray) -> Boolean) {
        var total = 0
        var leftover: Byte? = null
        while (!source.exhausted()) {
            val line = source.readUtf8LineStrict(4L * 1024 * 1024)
            if (!line.startsWith("data:")) continue
            val event = Json.parseToJsonElement(line.substringAfter(':').trim()).jsonObject
            val output = event["output"]?.jsonObject ?: throw SpeechFailure(VoiceOutputError.CLOUD_FAILED)
            val data = output["audio"]?.jsonObject?.get("data")?.jsonPrimitive?.contentOrNull
            if (!data.isNullOrBlank()) {
                val part = Base64.getDecoder().decode(data)
                total += part.size
                require(total <= 8 * 1024 * 1024)
                // PCM16 samples can straddle two network events.
                val joined = leftover?.let { byteArrayOf(it) + part } ?: part
                leftover = if (joined.size % 2 == 0) null else joined.last()
                val pcm = if (leftover == null) joined else joined.copyOf(joined.size - 1)
                if (pcm.isNotEmpty() && !send(pcm)) return
            }
            if (output["finish_reason"]?.jsonPrimitive?.contentOrNull == "stop") {
                if (total == 0 || leftover != null) break
                return
            }
        }
        throw SpeechFailure(VoiceOutputError.CLOUD_FAILED)
    }
}
