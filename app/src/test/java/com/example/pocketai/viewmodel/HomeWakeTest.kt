package com.example.pocketai.viewmodel

import com.example.pocketai.data.voice.WakeResult
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeWakeTest {
    private val chat = MutableStateFlow(ChatUiState())
    private val enabled = MutableStateFlow(false)
    private val status = MutableStateFlow(HomeWakeStatus.Idle)
    private val results = Channel<WakeResult>(Channel.UNLIMITED)
    private var starts = 0
    private var released = 0
    private var opens = 0

    private suspend fun watch() = monitorHomeWake(
        enabled = enabled,
        chat = chat,
        listen = { ready ->
            starts++
            ready()
            try {
                results.receive()
            } finally {
                released++
            }
        },
        onStatus = { status.value = it },
        onDetected = {
            assertEquals(starts, released)
            opens++
        },
        settleMillis = 0,
    )

    @Test
    fun pausesForAllExclusiveChatActivities() {
        val idle = ChatUiState()
        assertTrue(idle.canWake)
        assertTrue(idle.copy(input = "保留草稿").canWake)
        assertFalse(idle.copy(isListening = true).canWake)
        assertFalse(idle.copy(isGenerating = true).canWake)
        assertFalse(idle.copy(hasPlayback = true).canWake)
        assertFalse(idle.copy(isLoadingHistory = true).canWake)
        assertFalse(idle.copy(showConversationList = true).canWake)
        assertFalse(idle.copy(isLoadingConversations = true).canWake)
        assertFalse(idle.copy(deletingConversationId = "1").canWake)
        assertFalse(idle.copy(pendingCloudAction = CloudAction.SEND).canWake)
    }

    @Test
    fun manualRecordingAndLeavingCancelListeningWithoutOpeningChat() = runBlocking {
        withTimeout(3000) {
            val job = launch { watch() }
            enabled.value = true
            status.first { it == HomeWakeStatus.Listening }
            chat.value = ChatUiState(isListening = true)
            status.first { it == HomeWakeStatus.Idle }
            assertEquals(1, released)
            chat.value = ChatUiState()
            status.first { it == HomeWakeStatus.Listening }
            enabled.value = false
            status.first { it == HomeWakeStatus.Idle }
            assertEquals(2, released)
            enabled.value = true
            status.first { it == HomeWakeStatus.Listening }
            job.cancelAndJoin()
            assertEquals(3, released)
            assertEquals(HomeWakeStatus.Idle, status.value)
            assertEquals(0, opens)
        }
    }

    @Test
    fun detectionOpensOnceAfterReleaseAndNeverSubmitsTheWakeWord() = runBlocking {
        withTimeout(3000) {
            enabled.value = true
            val job = launch { watch() }
            status.first { it == HomeWakeStatus.Listening }
            chat.value = ChatUiState(input = "草稿")
            results.send(WakeResult.DETECTED)
            results.send(WakeResult.DETECTED)
            status.first { it == HomeWakeStatus.Idle }
            job.cancelAndJoin()
            assertEquals(1, starts)
            assertEquals(1, opens)
            assertEquals("草稿", chat.value.input)
        }
    }

    @Test
    fun permissionAndAudioErrorsPauseWithoutRetryLoops() = runBlocking {
        withTimeout(3000) {
            enabled.value = true
            val job = launch { watch() }
            results.send(WakeResult.PERMISSION)
            status.first { it == HomeWakeStatus.NoPermission }
            enabled.value = false
            status.first { it == HomeWakeStatus.Idle }
            enabled.value = true
            results.send(WakeResult.AUDIO_ERROR)
            status.first { it == HomeWakeStatus.Paused }
            job.cancelAndJoin()
            assertEquals(2, starts)
            assertEquals(0, opens)
        }
    }
}
