package com.example.pocketai.ui

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import com.example.pocketai.ui.theme.themeTransition
import com.example.pocketai.ui.theme.enterPage
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketai.desktop.FloatingAssistantService
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.viewmodel.ChatViewModel
import kotlinx.coroutines.flow.first
import com.example.pocketai.ui.chat.ChatRoute
import com.example.pocketai.ui.settings.SettingsRoute
import com.example.pocketai.ui.voice.VoiceChatRoute

@Composable
fun PocketAiApp(wakeRequested: Boolean = false, onWakeHandled: () -> Unit = {}) {
    var showSettings by rememberSaveable { mutableStateOf(false) }

    var showVoiceChat by rememberSaveable { mutableStateOf(false) }

    var voiceEntry by rememberSaveable { mutableStateOf(0) }
    val chat: ChatViewModel = viewModel()
    val changed by FloatingAssistantService.changedConversation.collectAsStateWithLifecycle()
    LaunchedEffect(changed) {
        changed?.let {
            chat.refreshFloatingConversation(it)
            FloatingAssistantService.changedConversation.compareAndSet(it, null)
        }
    }
    PhoneCommandDialog(chat, showVoiceChat)
    if (wakeRequested) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            chat.dismissPhoneCommand()
            lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
            chat.closeConversationList()
            chat.dismissCloudRequest()
            showSettings = false
            voiceEntry++
            showVoiceChat = true
            onWakeHandled()
        }
    }

    BackHandler(enabled = showSettings) {
        showSettings = false
    }

    Box(Modifier.background(MaterialTheme.colorScheme.surface)
        .themeTransition().enterPage(showVoiceChat to showSettings)) {
        when {
            showVoiceChat -> key(voiceEntry) {
                VoiceChatRoute(onExit = { showVoiceChat = false })
            }
            showSettings -> SettingsRoute(
                onNavigateBack = { showSettings = false },
            )
            else -> ChatRoute(
                onOpenSettings = { showSettings = true },
                onOpenVoiceChat = { showVoiceChat = true },
            )
        }
    }
}
