package com.example.pocketai.data.voice

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundWakeSessionTest {
    @Test
    fun lockScreenNeedsExplicitConsentAndNeverOverridesForeground() {
        assertFalse(canListenInBackground(hidden = true, unlocked = false, lockScreenEnabled = false))
        assertTrue(canListenInBackground(hidden = true, unlocked = false, lockScreenEnabled = true))
        assertTrue(canListenInBackground(hidden = true, unlocked = true, lockScreenEnabled = false))
        assertTrue(canListenInBackground(hidden = true, unlocked = true, lockScreenEnabled = true))
        for (unlocked in listOf(false, true)) {
            for (optedIn in listOf(false, true)) {
                assertFalse(canListenInBackground(hidden = false, unlocked = unlocked, lockScreenEnabled = optedIn))
            }
        }
    }

    @Test
    fun invitationIsSingleUseExpiresAndCannotBeReplayed() {
        val invitation = WakeInvitation()
        val old = invitation.issue(0)
        assertFalse(invitation.consume(null, 1))
        assertFalse(invitation.consume("unrelated", 1))
        assertFalse(invitation.consume(old, INVITATION_MS))
        val fresh = invitation.issue(INVITATION_MS)
        assertFalse(invitation.consume(old, INVITATION_MS))
        assertTrue(invitation.consume(fresh, INVITATION_MS + 1))
        assertFalse(invitation.consume(fresh, INVITATION_MS + 2))
        val cancelled = invitation.issue(40_000)
        invitation.clear()
        assertFalse(invitation.consume(cancelled, 40_001))
    }

    @Test
    fun visibilityOrLockCancelsMicAndStopDoesNotPublishAnInvitation() = runBlocking {
        withTimeout(3000) {
            val eligible = MutableStateFlow(false)
            val events = Channel<String>(Channel.UNLIMITED)
            val job = launch {
                monitorBackgroundWake(
                    eligible,
                    listen = { ready ->
                        ready()
                        try { awaitCancellation() } finally { events.trySend("released") }
                    },
                    onListening = { events.trySend("listening") },
                    onDetected = { error("Unexpected detection") },
                    onPaused = { events.trySend("paused") },
                    onFailure = { error("Unexpected failure") },
                    settleMillis = 0,
                )
            }
            eligible.value = true
            assertEquals("listening", events.receive())
            eligible.value = false
            assertEquals("released", events.receive())
            assertEquals("paused", events.receive())
            eligible.value = true
            assertEquals("listening", events.receive())
            job.cancelAndJoin()
            assertEquals("released", events.receive())
            assertEquals("paused", events.receive())
        }
    }

    @Test
    fun detectionReleasesBeforeNotificationAndResumesOnlyAfterExpiry() = runBlocking {
        withTimeout(3000) {
            var starts = 0
            val events = Channel<String>(Channel.UNLIMITED)
            val job = launch {
                monitorBackgroundWake(
                    MutableStateFlow(true),
                    listen = { ready ->
                        ready()
                        events.trySend("released")
                        if (++starts == 1) WakeResult.DETECTED else WakeResult.AUDIO_ERROR
                    },
                    onListening = { events.trySend("listening") },
                    onDetected = { events.trySend("invited") },
                    onPaused = { events.trySend("paused") },
                    onFailure = { events.trySend(it.name) },
                    settleMillis = 0,
                    invitationMillis = 10,
                )
            }
            val expected = listOf("listening", "released", "invited", "paused", "listening",
                "released", "AUDIO_ERROR", "paused")
            assertEquals(expected, List(expected.size) { events.receive() })
            job.cancelAndJoin()
            assertEquals(2, starts)
        }
    }
}
