package com.example.pocketai.data.engine

import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAiEngineTest {
    private class FakeSession(private val source: () -> Flow<String>) : LocalSession {
        val events = mutableListOf<String>()

        override suspend fun load(): Flow<String> {
            events += "load"
            return source()
        }

        override fun cancel() {
            events += "cancel"
        }

        override fun close() {
            events += "close"
        }
    }

    @Test
    fun emitsTextInOrderAndPreservesSpacesAndLineBreaks() = runBlocking {
        val session = FakeSession { flowOf("", "你好", " ", "世界", "\n", "！") }
        val reply = localReplyFlow { session }
        assertTrue(session.events.isEmpty())
        assertEquals(listOf("你好", " ", "世界", "\n", "！"), reply.toList())
        assertEquals(listOf("load", "close"), session.events)
    }

    @Test
    fun firstChunkArrivesBeforeCompletionAndCancellationClosesSession() = runBlocking {
        val session = FakeSession {
            flow {
                emit("第一段")
                awaitCancellation()
            }
        }
        val first = withTimeout(3000) { localReplyFlow { session }.first() }
        assertEquals("第一段", first)
        assertEquals(listOf("load", "cancel", "close"), session.events)
    }

    @Test
    fun emptyReplyIsRejected() = runBlocking {
        val session = FakeSession { flowOf("", " ", "\n") }
        assertEquals(AiErrorKind.EMPTY_RESPONSE, failure(session))
        assertEquals(listOf("load", "close"), session.events)
    }

    @Test
    fun loadFailureStillReleasesResources() = runBlocking {
        val session = FakeSession { error("Initialization failed") }
        assertEquals(AiErrorKind.LOCAL_MODEL_LOAD_FAILED, failure(session))
        assertEquals(listOf("load", "close"), session.events)
    }

    @Test
    fun inferenceFailureAfterFirstChunkIsNotReportedAsSuccess() = runBlocking {
        val session = FakeSession {
            flow {
                emit("未完成")
                error("Inference interrupted")
            }
        }
        val chunks = mutableListOf<String>()
        assertEquals(AiErrorKind.LOCAL_MODEL_INFERENCE_FAILED, failure(session, chunks))
        assertEquals(listOf("未完成"), chunks)
        assertEquals(listOf("load", "close"), session.events)
    }

    private suspend fun failure(
        session: FakeSession,
        chunks: MutableList<String> = mutableListOf(),
    ): AiErrorKind {
        try {
            localReplyFlow { session }.toList(chunks)
        } catch (error: AiException) {
            return error.error.kind
        }
        error("Expected local inference to fail")
    }
}
