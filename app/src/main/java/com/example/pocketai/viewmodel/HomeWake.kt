package com.example.pocketai.viewmodel

import com.example.pocketai.data.voice.WakeResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

enum class HomeWakeStatus { Idle, Listening, NoPermission, Paused }

internal val ChatUiState.canWake: Boolean
    get() = !isListening && !isGenerating && !hasPlayback && !isLoadingHistory &&
        !showConversationList && !isLoadingConversations && deletingConversationId == null &&
        pendingCloudAction == null

/** Runs only in the focused home route's resumed scope. No detection is queued for later. */
internal suspend fun monitorHomeWake(
    enabled: Flow<Boolean>,
    chat: StateFlow<ChatUiState>,
    listen: suspend (() -> Unit) -> WakeResult,
    onStatus: (HomeWakeStatus) -> Unit,
    onDetected: () -> Unit,
    settleMillis: Long = 600L,
) {
    try {
        enabled.combine(chat) { optedIn, state -> optedIn && state.canWake }
            .distinctUntilChanged()
            .collectLatest { eligible ->
                onStatus(HomeWakeStatus.Idle)
                if (!eligible) return@collectLatest
                // Allow playback and the previous recognizer to wind down before opening the mic.
                delay(settleMillis)
                if (!chat.value.canWake) return@collectLatest
                val result = listen { onStatus(HomeWakeStatus.Listening) }
                currentCoroutineContext().ensureActive()
                onStatus(HomeWakeStatus.Idle)
                if (!chat.value.canWake) return@collectLatest
                when (result) {
                    WakeResult.DETECTED -> onDetected()
                    WakeResult.PERMISSION -> onStatus(HomeWakeStatus.NoPermission)
                    else -> onStatus(HomeWakeStatus.Paused)
                }
            }
    } finally {
        onStatus(HomeWakeStatus.Idle)
    }
}
