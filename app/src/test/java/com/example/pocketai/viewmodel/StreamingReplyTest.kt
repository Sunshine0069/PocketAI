package com.example.pocketai.viewmodel

import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingReplyTest {
    @Test
    fun burstShowsFirstChunkAndFlushesFinalText() = runBlocking {
        val drafts = mutableListOf<String>()
        val reply = StreamingReply()
        val result = reply.collect(flowOf("你", "好", " ", "世", "界"), drafts::add)
        assertEquals(listOf("你", "你好 世界"), drafts)
        assertEquals("你好 世界", result)
        assertFalse(reply.stopped)
    }

    @Test
    fun pendingTextAppearsDuringAnUpstreamPause() = runBlocking {
        val reply = StreamingReply()
        val updated = CompletableDeferred<Unit>()
        val task = async {
            reply.collect(flow {
                emit("A")
                emit("B")
                awaitCancellation()
            }) { if (it == "AB") updated.complete(Unit) }
        }
        withTimeout(3.seconds) { updated.await() }
        reply.stop()
        assertEquals("AB", task.await())
    }

    @Test
    fun explicitStopReturnsBufferedTextAndCancelsSource() = runBlocking {
        val reply = StreamingReply()
        val drafts = mutableListOf<String>()
        val ready = CompletableDeferred<Unit>()
        var cancelled = false
        val task = async {
            reply.collect(flow {
                try {
                    emit("一")
                    emit("二")
                    ready.complete(Unit)
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            }, drafts::add)
        }
        withTimeout(3.seconds) { ready.await() }
        reply.stop()
        reply.stop()
        assertEquals("一二", task.await())
        assertEquals("一二", drafts.last())
        assertTrue(cancelled && reply.stopped)
    }

    @Test
    fun stoppingBeforeCollectionDoesNotStartInference() = runBlocking {
        val reply = StreamingReply()
        reply.stop()
        assertNull(reply.collect(flow { error("Unexpected collection") }) {})
    }

    @Test
    fun cancellingOwnerNeverReturnsPartialTextForSaving() = runBlocking {
        val reply = StreamingReply()
        val ready = CompletableDeferred<Unit>()
        var returned = false
        val parent = launch {
            reply.collect(flow {
                emit("片段")
                ready.complete(Unit)
                awaitCancellation()
            }) {}
            returned = true
        }
        withTimeout(3.seconds) { ready.await() }
        parent.cancelAndJoin()
        assertFalse(returned)
    }

    @Test
    fun failurePublishesLastDraftButPropagatesError() = runBlocking {
        val drafts = mutableListOf<String>()
        try {
            StreamingReply().collect(flow {
                emit("未")
                emit("完成")
                throw AiException(AiError(AiErrorKind.NETWORK))
            }, drafts::add)
            error("Expected network failure")
        } catch (error: AiException) {
            assertEquals(AiErrorKind.NETWORK, error.error.kind)
        }
        assertEquals("未完成", drafts.last())
    }
}
