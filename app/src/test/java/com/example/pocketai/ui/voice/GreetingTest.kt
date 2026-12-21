package com.example.pocketai.ui.voice

import com.example.pocketai.data.voice.VoiceInputEvent
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.viewmodel.VoiceSession
import com.example.pocketai.viewmodel.VoiceStage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GreetingTest {
    private val events = mutableListOf<String>()
    private val session = VoiceSession(
        listen = {
            events += "mic"
            VoiceInputEvent.Error(VoiceInputError.NETWORK)
        },
        reply = { error("Greeting must not start a model request") },
        awaitPlayback = { error("Greeting must not start a reply") },
        settleMillis = 0L,
    )

    @Test
    fun eachEntryGreetsOnceBeforeOpeningTheMic() = runBlocking {
        repeat(2) {
            session.enter({ true }) {
                assertTrue(session.state.value.greeting)
                session.playbackStarted()
                assertEquals(VoiceStage.Speaking, session.state.value.stage)
                events += "welcome"
                null
            }
        }
        assertEquals(listOf("welcome", "mic", "welcome", "mic"), events)
    }

    @Test
    fun missingPermissionEmitsOneRequestAndNeverOpensMic() = runBlocking {
        session.enter({ false }) { events += "welcome"; null }
        assertTrue(session.takeMicRequest())
        assertFalse(session.takeMicRequest())
        assertEquals(listOf("welcome"), events)
    }

    @Test
    fun skipWaitsForPlaybackCleanupThenListens() = runBlocking {
        withTimeout(2000L) {
            val started = CompletableDeferred<Unit>()
            val job = launch {
                session.enter({ true }) {
                    started.complete(Unit)
                    try { awaitCancellation() } finally { events += "stopped" }
                }
            }
            started.await()
            session.skipGreeting()
            job.join()
            assertEquals(listOf("stopped", "mic"), events)
        }
    }

    @Test
    fun leavingDuringPlaybackDoesNotReopenMicrophone() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val job = launch {
            session.enter({ true }) {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        job.cancelAndJoin()
        session.reset(muted = true)
        assertEquals(VoiceStage.Muted, session.state.value.stage)
        assertTrue(events.isEmpty())
        assertFalse(session.takeMicRequest())
    }

    @Test
    fun unavailableVoiceDoesNotBlockListening() = runBlocking {
        session.enter({ true }) { VoiceOutputError.NOT_AVAILABLE }
        assertEquals(listOf("mic"), events)
    }
}
