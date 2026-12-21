package com.example.pocketai.data.voice

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-local session. No saved consent to restart a microphone service. */
internal class BackgroundWakeController(private val context: Context) {
    val notifications = WakeNotifications(context)
    val invitation = WakeInvitation()
    private val mutableState = MutableStateFlow(BackgroundWakeState.Off)
    val state = mutableState.asStateFlow()
    private val background = MutableStateFlow(false)
    val inBackground = background.asStateFlow()
    private val lockScreen = MutableStateFlow(false)
    val lockScreenEnabled = lockScreen.asStateFlow()
    private var visibleWindows = 0

    fun windowStarted() {
        visibleWindows++
        background.value = false
    }

    fun windowStopped(recreating: Boolean) {
        visibleWindows--
        if (visibleWindows == 0 && !recreating) background.value = true
    }

    fun start() {
        if (visibleWindows == 0 || state.value == BackgroundWakeState.Starting ||
            state.value == BackgroundWakeState.Active) return
        try {
            notifications.prepare()
            if (!notifications.available()) {
                finish(BackgroundWakeState.Blocked)
                return
            }
            mutableState.value = BackgroundWakeState.Starting
            context.startForegroundService(Intent(context, BackgroundWakeService::class.java))
        } catch (_: SecurityException) {
            finish(BackgroundWakeState.Blocked)
        } catch (_: IllegalStateException) {
            finish(BackgroundWakeState.Failed)
        }
    }

    fun started() {
        mutableState.value = BackgroundWakeState.Active
    }

    fun setLockScreenEnabled(enabled: Boolean) {
        if (!enabled || (visibleWindows > 0 && state.value == BackgroundWakeState.Active)) {
            lockScreen.value = enabled
        }
    }

    fun stop() {
        lockScreen.value = false
        invitation.clear()
        context.stopService(Intent(context, BackgroundWakeService::class.java))
    }

    fun finish(result: BackgroundWakeState) {
        lockScreen.value = false
        invitation.clear()
        mutableState.value = result
    }

    fun claim(intent: Intent): Boolean =
        state.value == BackgroundWakeState.Active &&
            invitation.consume(intent.getStringExtra(WakeNotifications.EXTRA_INVITE), SystemClock.elapsedRealtime())
}
