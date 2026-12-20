package com.example.pocketai.data.network

import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CloudApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: CloudApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = CloudApiClient(
            client = OkHttpClient(),
            requireHttps = false,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun stream() = client.stream(
        baseUrl = server.url("/v1").toString(),
        model = "test-model",
        apiKey = "dummy-token",
        messages = listOf(ChatMessage("1", ChatRole.USER, "Hello")),
    )

    private fun events(body: String) = MockResponse()
        .setHeader("Content-Type", "text/event-stream; charset=utf-8")
        .setBody(body)

    private suspend fun streamError(): AiException {
        try {
            stream().toList()
        } catch (error: AiException) {
            return error
        }
        error("Expected stream failure")
    }

    @Test
    fun stream_emitsDeltasAndIgnoresMetadata() = runBlocking {
        server.enqueue(events(
            ": keep-alive\r\n\r\n" +
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n" +
                "data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\n" +
                "data: {\"choices\":[\ndata: {\"delta\":{\"content\":\" 世界\"}}]}\n\n" +
                "data: {\"choices\":[]}\n\ndata: [DONE]\n\n",
        ))
        assertEquals(listOf("你好", " 世界"), stream().toList())
        val request = server.takeRequest()
        assertEquals("text/event-stream", request.getHeader("Accept"))
        assertTrue(request.body.readUtf8().contains("\"stream\":true"))
    }

    @Test
    fun stream_firstDeltaArrivesBeforeEndAndCollectorCanCancel() = runBlocking {
        // MockWebServer throttles the POST body too. Fit the request in the first window.
        val first = ":" + " ".repeat(512) + "\n\n" +
            "data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}\n\n"
        server.enqueue(
            events(first + "data: [DONE]\n\n")
                .throttleBody(first.length.toLong(), 4, TimeUnit.SECONDS),
        )
        assertEquals("Hi", withTimeout(2000) { stream().first() })
    }

    @Test
    fun stream_rejectsTruncatedReply() = runBlocking {
        server.enqueue(events("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n"))
        assertEquals(AiErrorKind.INVALID_RESPONSE, streamError().error.kind)
    }

    @Test
    fun stream_rejectsMalformedAndEmptyEvents() = runBlocking {
        server.enqueue(events("data: invalid\n\n"))
        assertEquals(AiErrorKind.INVALID_RESPONSE, streamError().error.kind)
        server.enqueue(events("data: [DONE]\n\n"))
        assertEquals(AiErrorKind.EMPTY_RESPONSE, streamError().error.kind)
    }

    @Test
    fun stream_mapsHttpAndInBandErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        assertEquals(AiErrorKind.RATE_LIMITED, streamError().error.kind)
        server.enqueue(events("data: {\"error\":{\"message\":\"Invalid dummy-token\"}}\n\n"))
        val error = streamError().error
        assertEquals(AiErrorKind.API_REJECTED, error.kind)
        assertEquals("Invalid ***", error.detail)
    }

    @Test
    fun stream_acceptsRegularJsonWithoutRetrying() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"complete"}}]}"""),
        )
        assertEquals(listOf("complete"), stream().toList())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun complete_returnsAssistantMessage() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":"Hi there!"}}]}""",
                ),
        )

        val reply = client.complete(
            baseUrl = server.url("/v1").toString(),
            model = "test-model",
            apiKey = "dummy-token",
            messages = listOf(
                ChatMessage(
                    id = "1",
                    role = ChatRole.USER,
                    content = "Hello",
                    createdAtMillis = 1L,
                ),
            ),
        )

        assertEquals("Hi there!", reply)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer dummy-token", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"model\":\"test-model\""))
        assertTrue(body.contains("\"role\":\"user\""))
        assertTrue(body.contains("\"content\":\"Hello\""))
    }

    @Test
    fun complete_mapsUnauthorizedResponseToAuthenticationError() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"message":"Invalid token"}}"""),
        )

        val exception = try {
            client.complete(
                baseUrl = server.url("/v1").toString(),
                model = "test-model",
                apiKey = "dummy-token",
                messages = listOf(
                    ChatMessage(
                        id = "1",
                        role = ChatRole.USER,
                        content = "Hello",
                        createdAtMillis = 1L,
                    ),
                ),
            )
            null
        } catch (error: AiException) {
            error
        }

        assertNotNull(exception)
        assertEquals(AiErrorKind.AUTHENTICATION, exception?.error?.kind)
    }

    @Test
    fun complete_rejectsHttpWhenHttpsRequired() = runBlocking {
        val secureClient = CloudApiClient(client = OkHttpClient())

        val exception = try {
            secureClient.complete(
                baseUrl = "http://example.com/v1",
                model = "test-model",
                apiKey = "dummy-token",
                messages = listOf(
                    ChatMessage(
                        id = "1",
                        role = ChatRole.USER,
                        content = "Hello",
                        createdAtMillis = 1L,
                    ),
                ),
            )
            null
        } catch (error: AiException) {
            error
        }

        assertEquals(AiErrorKind.INVALID_CONFIGURATION, exception?.error?.kind)
    }
}
