package com.example.pocketai

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.pocketai.desktop.DesktopEntry
import com.example.pocketai.desktop.FloatingAssistantService
import com.example.pocketai.ui.PocketAiApp
import com.example.pocketai.ui.theme.PocketaiTheme

class MainActivity : ComponentActivity() {
    private val wake get() = (application as PocketAiApplication).container.backgroundWake
    private var wakeRequested by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (DesktopEntry.isVoice(intent) || wake.claim(intent)) wakeRequested = true
    }

    override fun onStart() {
        FloatingAssistantService.appVisible.value = true
        wake.windowStarted()
        super.onStart()
    }

    override fun onResume() {
        super.onResume()
        // onNewIntent is delivered before resume. Returning via the launcher discards any unused invitation.
        if (wakeRequested && getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false) {
            wakeRequested = false
        }
        wake.invitation.clear()
    }

    override fun onStop() {
        super.onStop()
        wake.windowStopped(isChangingConfigurations)
        if (!isChangingConfigurations) FloatingAssistantService.appVisible.value = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        wakeRequested = (savedInstanceState == null && DesktopEntry.isVoice(intent)) || wake.claim(intent)
        enableEdgeToEdge()
        setContent {
            PocketaiTheme {
                PocketAiApp(wakeRequested = wakeRequested, onWakeHandled = { wakeRequested = false })
            }
        }
    }
}
