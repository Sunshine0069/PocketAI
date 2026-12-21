package com.example.pocketai.data.network

import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.model.VoiceProfile
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class QwenSpeechClientTest {
    private val server = MockWebServer()
    private lateinit var client: QwenSpeechClient

    @Before
    fun setUp() {
        server.start()
        client = QwenSpeechClient(OkHttpClient(), server.url("/speech").toString())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun event(data: String, reason: String = "null") =
        """data: {"output":{"audio":{"data":"$data"},"finish_reason":"$reason"}}""" + "\n\n"

    private suspend fun synthesize(text: String, profile: VoiceProfile, key: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        client.stream(text, profile, key).collect { bytes.write(it) }
        return bytes.toByteArray()
    }

    @Test
    fun firstPcmIsAvailableBeforeServerFinishes() = runBlocking {
        // Force the mock server to flush a full Okio segment before it throttles the tail.
        val first = event("AQI=") + ":" + " ".repeat(8192) + "\n\n"
        server.enqueue(MockResponse().setBody(first + event("AwQ=", "stop"))
            .throttleBody(first.length.toLong(), 3, TimeUnit.SECONDS))
        val pcm = withTimeout(2.seconds) {
            client.stream("早上好", VoiceProfile.SERENA, "test-only").first()
        }
        assertArrayEquals(byteArrayOf(1, 2), pcm)
    }

    @Test
    fun reassemblesSamplesSplitAcrossEvents() = runBlocking {
        server.enqueue(MockResponse().setBody(event("AQ==") + event("AgM=") + event("BA==", "stop")))
        val chunks = client.stream("你好", VoiceProfile.CHERRY, "test-only").toList()
        assertEquals(2, chunks.size)
        assertArrayEquals(byteArrayOf(1, 2), chunks[0])
        assertArrayEquals(byteArrayOf(3, 4), chunks[1])
    }

    @Test
    fun sendsOnlyPhraseAndSelectedVoiceAndJoinsPcm() = runBlocking {
        for ((profile, expected) in listOf(VoiceProfile.SERENA to "Serena", VoiceProfile.CHERRY to "Cherry")) {
            server.enqueue(MockResponse().setBody(
                ":keepalive\n\n" + event("AQI=") + event("AwQ=") + event("", "stop"),
            ))
            val audio = synthesize("你好，傻妞。", profile, "test-only")
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), audio)
            val request = checkNotNull(server.takeRequest(2, TimeUnit.SECONDS))
            assertEquals("Bearer test-only", request.getHeader("Authorization"))
            assertEquals("enable", request.getHeader("X-DashScope-SSE"))
            val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("qwen3-tts-flash", body.getValue("model").jsonPrimitive.content)
            val input = body.getValue("input").jsonObject
            assertEquals(setOf("text", "language_type", "voice"), input.keys)
            assertEquals("你好，傻妞。", input.getValue("text").jsonPrimitive.content)
            assertEquals(expected, input.getValue("voice").jsonPrimitive.content)
            assertEquals("Chinese", input.getValue("language_type").jsonPrimitive.content)
        }
    }

    private suspend fun failure(): VoiceOutputError {
        try {
            synthesize("你好", VoiceProfile.SERENA, "test-only")
            error("Expected failure")
        } catch (failure: SpeechFailure) {
            assertFalse(failure.message.orEmpty().contains("test-only"))
            return failure.reason
        }
    }

    @Test
    fun badKeyAndLimitAreReportedSeparately() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("test-only"))
        assertEquals(VoiceOutputError.CLOUD_KEY, failure())
        server.enqueue(MockResponse().setResponseCode(429))
        assertEquals(VoiceOutputError.CLOUD_LIMIT, failure())
    }

    @Test
    fun rejectsMalformedEmptyOddOrUnfinishedAudioStreams() = runBlocking {
        for (body in listOf(event("invalid!", "stop"), event("", "stop"), event("AQ==", "stop"), event("AQI="))) {
            server.enqueue(MockResponse().setBody(body))
            assertEquals(VoiceOutputError.CLOUD_FAILED, failure())
        }
    }

    @Test
    fun rejectsRedirectWithoutForwardingCredentials() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", server.url("/other")))
        assertEquals(VoiceOutputError.CLOUD_FAILED, failure())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun noRequestForPhoneVoiceOrMissingKey() = runBlocking {
        for (profile in VoiceProfile.entries) {
            val result = runCatching { synthesize("测试", profile, "") }
            assertTrue(result.isFailure)
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cancellingStopsPendingSynthesis() = runBlocking {
        server.enqueue(MockResponse().setBody(event("AQI=", "stop")).setBodyDelay(2, TimeUnit.SECONDS))
        val task = launch(start = CoroutineStart.UNDISPATCHED) {
            synthesize("取消", VoiceProfile.SERENA, "test-only")
        }
        withContext(Dispatchers.IO) { checkNotNull(server.takeRequest(2, TimeUnit.SECONDS)) }
        withTimeout(1.seconds) { task.cancelAndJoin() }
        assertTrue(task.isCancelled)
    }
}
