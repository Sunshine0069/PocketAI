package com.example.pocketai.desktop

import android.app.KeyguardManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.R
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.ChatRole
import com.example.pocketai.ui.PhoneCommandDialog
import com.example.pocketai.ui.chat.aiErrorMessage
import com.example.pocketai.ui.chat.speechErrorMessage
import com.example.pocketai.ui.chat.voiceErrorMessage
import com.example.pocketai.ui.theme.AppTheme
import com.example.pocketai.ui.voice.VoiceChatRoute
import com.example.pocketai.viewmodel.*

internal class FloatingChatActivity : ComponentActivity() {
    private val chat by viewModels<ChatViewModel>()
    private val wake get() = (application as PocketAiApplication).container.backgroundWake

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!FloatingAssistantService.running.value || getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setFinishOnTouchOutside(true)
        val textMode = intent.getBooleanExtra(TEXT_MODE, false)
        setContent {
            val running by FloatingAssistantService.running.collectAsStateWithLifecycle()
            LaunchedEffect(running) { if (!running) finish() }
            AppTheme {
                PhoneCommandDialog(chat, !textMode)
                Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 3.dp) {
                    Column(Modifier.width(348.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (textMode) CompactText(chat, ::finish)
                        else VoiceChatRoute(onExit = ::finish, viewModel = chat, compact = true)
                    }
                }
            }
        }
    }

    override fun onStart() {
        FloatingAssistantService.panelVisible.value = true
        wake.windowStarted()
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        wake.windowStopped(isChangingConfigurations)
        if (!isChangingConfigurations) {
            chat.lastSavedConversationId?.let {
                FloatingAssistantService.changedConversation.value = it
            }
            FloatingAssistantService.panelVisible.value = false
            finish()
        }
    }

    companion object { const val TEXT_MODE = "text_mode" }
}

@Composable
private fun Bubble(status: String, message: String) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(remember { portrait(context).asImageBitmap() }, null, Modifier.size(46.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Surface(shape = MaterialTheme.shapes.medium.copy(topStart = CornerSize(4.dp)),
                color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(message, Modifier.heightIn(max = 144.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun CompactVoice(voice: VoiceState, partial: String?, audioError: String?,
    onSpeak: () -> Unit, onMute: () -> Unit, onExit: () -> Unit) {
    val status = stringResource(if (voice.greeting) R.string.voice_chat_welcome else when (voice.stage) {
        VoiceStage.Listening -> R.string.voice_chat_listening
        VoiceStage.Thinking -> R.string.voice_chat_thinking
        VoiceStage.Speaking -> R.string.voice_chat_speaking
        VoiceStage.Muted -> R.string.voice_chat_muted
        VoiceStage.Resuming -> R.string.voice_chat_resuming
        VoiceStage.Ready -> R.string.voice_chat_ready
    })
    val error = audioError ?: voice.inputError?.let { voiceErrorMessage(it) }
        ?: voice.outputError?.let { speechErrorMessage(it) }
        ?: voice.aiError?.let { aiErrorMessage(it) }
    Bubble(status, error ?: when {
        voice.greeting -> stringResource(R.string.voice_chat_greeting)
        voice.greetingFailed -> stringResource(R.string.voice_chat_welcome_error)
        voice.stage == VoiceStage.Listening -> voice.question.ifBlank { stringResource(R.string.orb_placeholder) }
        else -> partial?.takeIf { it.isNotBlank() } ?: voice.answer.ifBlank { voice.question.ifBlank { status } }
    })
    val idle = voice.stage == VoiceStage.Muted || voice.stage == VoiceStage.Ready
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = onExit) { Text(stringResource(R.string.voice_chat_end)) }
        if (!idle) TextButton(onClick = onMute) { Text(stringResource(R.string.voice_chat_mute)) }
        Button(onClick = onSpeak) {
            Text(stringResource(when {
                idle -> R.string.orb_begin
                voice.greeting -> R.string.orb_skip
                voice.stage == VoiceStage.Listening -> R.string.orb_done
                else -> R.string.orb_pause
            }))
        }
    }
}

@Composable
private fun CompactText(chat: ChatViewModel, close: () -> Unit) {
    val state by chat.uiState.collectAsStateWithLifecycle()
    DisposableEffect(chat) {
        chat.onChatScreenVisible()
        onDispose { chat.onChatScreenHidden() }
    }
    // Do not preview an earlier private conversation over another app.
    var previous by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val answer = state.messages.lastOrNull()?.takeIf {
        previous != null && previous != it.id && it.role == ChatRole.ASSISTANT
    }
    Bubble(stringResource(if (state.selectedEngine == AiEngineType.REMOTE) R.string.chat_remote_model else R.string.chat_local_model),
        state.error?.let { aiErrorMessage(it) } ?: state.pendingReply?.content?.takeIf { it.isNotBlank() }
        ?: when {
            state.isGenerating -> stringResource(R.string.voice_chat_thinking)
            answer != null -> answer.content
            !state.isSelectedEngineAvailable -> stringResource(R.string.orb_unavailable)
            else -> stringResource(R.string.orb_placeholder)
        })
    OutlinedTextField(state.input, chat::onInputChange, Modifier.fillMaxWidth(), maxLines = 3,
        placeholder = { Text(stringResource(R.string.orb_placeholder)) })
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = close) { Text(stringResource(R.string.orb_close)) }
        Spacer(Modifier.weight(1f))
        if (state.hasPlayback) TextButton(onClick = chat::stopSpeaking) { Text(stringResource(R.string.chat_stop_playback)) }
        if (state.isGenerating) Button(onClick = chat::stopGeneration) { Text(stringResource(R.string.chat_stop)) }
        else Button(enabled = state.canSend, onClick = {
            previous = state.messages.lastOrNull()?.id.orEmpty()
            chat.sendMessage()
        }) {
            Text(stringResource(R.string.chat_send))
        }
    }
    if (state.pendingCloudAction != null) {
        AlertDialog(onDismissRequest = chat::dismissCloudRequest,
            title = { Text(stringResource(R.string.chat_cloud_title)) },
            text = { Text(stringResource(R.string.chat_cloud_body)) },
            confirmButton = { TextButton(onClick = chat::confirmCloudRequest) { Text(stringResource(R.string.chat_cloud_confirm)) } },
            dismissButton = { TextButton(onClick = chat::dismissCloudRequest) { Text(stringResource(R.string.chat_history_delete_cancel)) } })
    }
}
