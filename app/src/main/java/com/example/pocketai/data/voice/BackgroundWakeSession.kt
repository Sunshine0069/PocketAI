package com.example.pocketai.data.voice

import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal const val INVITATION_MS = 30_000L

internal fun canListenInBackground(hidden: Boolean, unlocked: Boolean, lockScreenEnabled: Boolean): Boolean =
    hidden && (unlocked || lockScreenEnabled)

/** Only a current notification can request voice chat. All calls happen on Main. */
internal class WakeInvitation {
    private var token: String? = null
    private var expires = 0L

    fun issue(now: Long): String = UUID.randomUUID().toString().also {
        token = it
        expires = now + INVITATION_MS
    }

    fun consume(candidate: String?, now: Long): Boolean {
        if (candidate == null || candidate != token || now >= expires) return false
        clear()
        return true
    }

    fun clear() {
        token = null
    }
}

internal enum class BackgroundWakeState { Off, Starting, Active, Blocked, Failed }

/** Cancellation closes the recorder before either another listener or the invitation can start. */
internal suspend fun monitorBackgroundWake(
    eligible: Flow<Boolean>,
    listen: suspend (() -> Unit) -> WakeResult,
    onListening: () -> Unit,
    onDetected: () -> Unit,
    onPaused: () -> Unit,
    onFailure: (WakeResult) -> Unit,
    settleMillis: Long = 100L,
    invitationMillis: Long = INVITATION_MS,
) {
    eligible.distinctUntilChanged().collectLatest { allowed ->
        if (!allowed) return@collectLatest
        try {
            while (true) {
                delay(settleMillis)
                val result = listen(onListening)
                currentCoroutineContext().ensureActive()
                if (result != WakeResult.DETECTED) {
                    onFailure(result)
                    return@collectLatest
                }
                onDetected()
                delay(invitationMillis)
                onPaused()
            }
        } finally {
            onPaused()
        }
    }
}
