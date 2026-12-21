package com.example.pocketai.data.voice

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import com.example.pocketai.PocketAiApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BackgroundWakeService : Service() {
    private val container get() = (application as PocketAiApplication).container
    private val control get() = container.backgroundWake
    private val notices get() = control.notifications
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val unlocked = MutableStateFlow(false)
    private var registered = false
    private var stopping = false
    private var outcome = BackgroundWakeState.Off

    private fun screenAvailable() =
        getSystemService(PowerManager::class.java)?.isInteractive == true &&
            getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            unlocked.value = intent.action != Intent.ACTION_SCREEN_OFF && screenAvailable()
            if (!unlocked.value && !control.lockScreenEnabled.value) control.invitation.clear()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == WakeNotifications.STOP || stopping) {
            shutdown()
            return START_NOT_STICKY
        }
        if (registered) return START_NOT_STICKY
        if (control.state.value != BackgroundWakeState.Starting) {
            shutdown()
            return START_NOT_STICKY
        }
        try {
            if (!notices.available()) throw SecurityException()
            startForeground(WakeNotifications.STATUS_ID, notices.ongoing(false),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            registerReceiver(screen, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }, RECEIVER_NOT_EXPORTED)
            registered = true
            unlocked.value = screenAvailable()
            control.started()
            scope.launch {
                try {
                    watch()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: SecurityException) {
                    shutdown(BackgroundWakeState.Blocked)
                } catch (_: Exception) {
                    shutdown(BackgroundWakeState.Failed)
                }
            }
        } catch (_: SecurityException) {
            shutdown(BackgroundWakeState.Blocked)
        } catch (_: IllegalStateException) {
            shutdown(BackgroundWakeState.Failed)
        }
        return START_NOT_STICKY
    }

    private suspend fun watch() = coroutineScope {
        // A notification channel can be disabled while this process stays alive.
        launch {
            while (isActive) {
                delay(3000)
                if (!notices.available()) throw SecurityException()
                unlocked.value = screenAvailable()
            }
        }
        monitorBackgroundWake(
            eligible = combine(control.inBackground, unlocked, control.lockScreenEnabled) { hidden, ready, optedIn ->
                canListenInBackground(hidden, ready, optedIn)
            },
            listen = { ready ->
                if (!notices.available()) throw SecurityException()
                container.wakeWordEngine.listen(Long.MAX_VALUE, ready)
            },
            onListening = { updateStatus(true) },
            onDetected = {
                val optedIn = control.lockScreenEnabled.value
                if (canListenInBackground(control.inBackground.value, screenAvailable(), optedIn)) {
                    val token = control.invitation.issue(SystemClock.elapsedRealtime())
                    val entry = notices.invite(token, optedIn)
                    updateStatus(false, entry)
                }
            },
            onPaused = {
                // A returning activity can start before it receives the notification intent.
                if (control.inBackground.value) control.invitation.clear()
                notices.dismiss()
                if (!stopping) updateStatus(false)
            },
            onFailure = {
                shutdown(if (it == WakeResult.PERMISSION) BackgroundWakeState.Blocked else BackgroundWakeState.Failed)
            },
        )
    }

    private fun updateStatus(listening: Boolean, entry: android.app.PendingIntent? = null) {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException()
        }
        getSystemService(NotificationManager::class.java)?.notify(
            WakeNotifications.STATUS_ID,
            notices.ongoing(listening, entry),
        )
    }

    private fun shutdown(result: BackgroundWakeState = BackgroundWakeState.Off) {
        if (stopping) return
        stopping = true
        outcome = result
        scope.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        stopping = true
        scope.cancel()
        if (registered) unregisterReceiver(screen)
        control.finish(outcome)
        notices.dismiss()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
