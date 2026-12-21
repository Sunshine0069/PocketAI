package com.example.pocketai.data.voice

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pocketai.MainActivity
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.R
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Run on an unlocked emulator with microphone and notifications already granted. */
class BackgroundWakeNotificationTest {
    private fun await(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10000
        while (!condition()) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for $label" }
            SystemClock.sleep(100)
        }
    }

    @Test
    fun lockScreenInvitationIsOptInAndStopsWithService() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as PocketAiApplication
        val control = app.container.backgroundWake
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assumeTrue(listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS).all {
            app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        })
        val manager = checkNotNull(app.getSystemService(NotificationManager::class.java))
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { control.start() }
            await("foreground service") { control.state.value == BackgroundWakeState.Active }
            scenario.onActivity {
                check(!control.lockScreenEnabled.value)
                control.setLockScreenEnabled(true)
                check(control.lockScreenEnabled.value)
                val token = control.invitation.issue(SystemClock.elapsedRealtime())
                control.notifications.invite(token, control.lockScreenEnabled.value)
            }
            await("private notification with redacted lock screen content") {
                manager.activeNotifications.any {
                    it.notification.visibility == Notification.VISIBILITY_PRIVATE &&
                        it.notification.publicVersion?.extras?.getString(Notification.EXTRA_TITLE) ==
                        app.getString(R.string.wake_lock_invitation)
                }
            }
        } finally {
            instrumentation.runOnMainSync { control.stop() }
            scenario.close()
        }
        await("service shutdown") { control.state.value == BackgroundWakeState.Off }
        check(!control.lockScreenEnabled.value)
    }

    @Test
    fun tappingSystemInvitationReopensVoiceChat() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as PocketAiApplication
        val control = app.container.backgroundWake
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        fun findNode(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
            if (node == null) return null
            if (node.text?.toString() == label && node.isVisibleToUser) return node
            return (0 until node.childCount).firstNotNullOfOrNull { findNode(node.getChild(it), label) }
        }
        fun findText(label: String) = automation.windows.firstNotNullOfOrNull { findNode(it.root, label) }
        fun shell(command: String) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use { it.readBytes() }
        }
        assumeTrue(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk"))
        assumeTrue(listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS).all {
            app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        })
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { control.start() }
            await("foreground service") { control.state.value == BackgroundWakeState.Active }
            shell("input keyevent HOME")
            await("background") { control.inBackground.value }
            // Exercise real System UI and MainActivity independently of emulator audio injection.
            instrumentation.runOnMainSync {
                control.notifications.invite(control.invitation.issue(SystemClock.elapsedRealtime()))
            }
            SystemClock.sleep(1000)
            automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            val title = app.getString(R.string.wake_invite_title)
            fun invitation(): AccessibilityNodeInfo? =
                findText(title)
            await("invitation") { invitation() != null }
            SystemClock.sleep(600)
            val bounds = Rect()
            checkNotNull(invitation()).getBoundsInScreen(bounds)
            shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
            await("voice chat") {
                findText(app.getString(R.string.voice_chat_end)) != null
            }
        } finally {
            shell("cmd statusbar collapse")
            instrumentation.runOnMainSync { control.stop() }
            scenario.close()
        }
    }
}
