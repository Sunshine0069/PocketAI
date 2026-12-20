package com.example.pocketai.data.engine

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalEngineCacheTest {
    private class Runtime : AutoCloseable {
        var initializations = 0
        var closes = 0
        val closed = CompletableDeferred<Unit>()

        override fun close() {
            closes++
            closed.complete(Unit)
        }
    }

    private val created = mutableListOf<Runtime>()

    private fun cache(timeout: Duration = 2.minutes, failFirst: Boolean = false) =
        LocalEngineCache(
            create = { Runtime().also { created.add(it) } },
            initialize = {
                it.initializations++
                if (failFirst && created.size == 1) error("Failed to initialize")
            },
            idleTimeout = timeout,
        )

    @Test
    fun tenTurnsShareOneEngineButCloseTenSeparateSessions() = runBlocking {
        val cache = cache()
        val closedSessions = mutableListOf<Int>()
        repeat(10) { turn ->
            cache.withEngine({ "model" }) {
                val reply = localReplyFlow {
                    object : LocalSession {
                        override suspend fun load(): Flow<String> = flowOf("第", turn.toString())
                        override fun cancel() = Unit
                        override fun close() { closedSessions.add(turn) }
                    }
                }
                assertEquals(listOf("第", turn.toString()), reply.toList())
            }
        }
        assertEquals(1, created.single().initializations)
        assertEquals(0, created.single().closes)
        assertEquals((0..9).toList(), closedSessions)
        cache.releaseWhenIdle().join()
        assertEquals(1, created.single().closes)
    }

    @Test
    fun idleTimerExpiresAndNextTurnReinitializes() = runBlocking {
        val cache = cache(50.milliseconds)
        val first = cache.withEngine({ "model" }) { it }
        withTimeout(3.seconds) { first.closed.await() }
        val next = cache.withEngine({ "model" }) { it }
        assertNotSame(first, next)
        cache.releaseWhenIdle().join()
        assertEquals(1, first.closes)
    }

    @Test
    fun previousTimerCannotInterruptLongerActiveTurn() = runBlocking {
        val cache = cache(100.milliseconds)
        val first = cache.withEngine({ "model" }) { it }
        cache.withEngine({ "model" }) {
            assertSame(first, it)
            delay(200.milliseconds)
            assertFalse(first.closed.isCompleted)
        }
        cache.releaseWhenIdle().join()
    }

    @Test
    fun waitingTurnAndExplicitReleaseDoNotOverlapInference() = runBlocking {
        val cache = cache()
        val finish = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            cache.withEngine({ "model" }) {
                finish.await()
                assertFalse(it.closed.isCompleted)
                it
            }
        }
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            cache.withEngine({ "model" }) { it }
        }
        val release = cache.releaseWhenIdle()
        assertFalse(second.isCompleted)
        assertFalse(release.isCompleted)
        finish.complete(Unit)
        assertSame(first.await(), second.await())
        release.join()
        assertEquals(1, created.single().closes)
    }

    @Test
    fun cancellationDropsEngineBeforeNextRequest() = runBlocking {
        val cache = cache()
        val running = launch(start = CoroutineStart.UNDISPATCHED) {
            cache.withEngine({ "model" }) { awaitCancellation() }
        }
        running.cancelAndJoin()
        assertEquals(1, created.single().closes)
        cache.withEngine({ "model" }) { assertNotSame(created.first(), it) }
        cache.releaseWhenIdle().join()
    }

    @Test
    fun initializationAndInferenceFailuresAreNotCached() = runBlocking {
        val cache = cache(failFirst = true)
        repeat(2) {
            val failure = runCatching { cache.withEngine({ "model" }) { error("Inference failed") } }
            assertTrue(failure.exceptionOrNull() is IllegalStateException)
            assertEquals(1, created.last().closes)
        }
        cache.withEngine({ "model" }) { assertEquals(3, created.size) }
        cache.releaseWhenIdle().join()
    }

    @Test
    fun deletingAndReinstallingSamePathInvalidatesCache() = runBlocking {
        val cache = cache()
        val first = cache.withEngine({ "model" }) { it }
        cache.changeModel { assertTrue(first.closed.isCompleted) }
        val second = cache.withEngine({ "model" }) { it }
        assertNotSame(first, second)
        cache.withEngine({ "other" }) { assertTrue(second.closed.isCompleted) }
        cache.releaseWhenIdle().join()
    }

    @Test
    fun mutationWaitsForActiveGeneration() = runBlocking {
        val cache = cache()
        val finish = CompletableDeferred<Unit>()
        val active = launch(start = CoroutineStart.UNDISPATCHED) {
            cache.withEngine({ "model" }) { finish.await() }
        }
        val change = async(start = CoroutineStart.UNDISPATCHED) {
            cache.changeModel { assertEquals(1, created.single().closes) }
        }
        assertFalse(change.isCompleted)
        finish.complete(Unit)
        active.join()
        change.await()
    }
}
