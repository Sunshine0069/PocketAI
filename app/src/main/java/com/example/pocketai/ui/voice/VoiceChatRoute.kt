package com.example.pocketai.ui.voice

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.viewmodel.ChatViewModel
import com.example.pocketai.viewmodel.VoiceStage

private enum class MicPrompt { Rationale, Settings }

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
internal fun VoiceChatRoute(onExit: () -> Unit, viewModel: ChatViewModel = viewModel(), compact: Boolean = false) {
    val chat by viewModel.uiState.collectAsStateWithLifecycle()
    val voice by viewModel.voiceState.collectAsStateWithLifecycle()
    val audio by viewModel.voiceAudio.collectAsStateWithLifecycle()
    val speechLevel = viewModel.speechLevel.collectAsStateWithLifecycle()
    var entered by rememberSaveable { mutableStateOf(false) }
    var captions by rememberSaveable { mutableStateOf(true) }
    var prompt by remember { mutableStateOf<MicPrompt?>(null) }
    var requesting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permission = Manifest.permission.RECORD_AUDIO
    fun needsExplanation() = context.activity()?.shouldShowRequestPermissionRationale(permission) == true

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (requesting && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            when {
                granted -> viewModel.startVoiceChat()
                !needsExplanation() -> prompt = MicPrompt.Settings
                else -> Toast.makeText(context, R.string.chat_voice_error_permission_denied, Toast.LENGTH_SHORT).show()
            }
        }
        requesting = false
    }
    fun requestMic() {
        if (!requesting) {
            requesting = true
            launcher.launch(permission)
        }
    }
    fun begin() {
        if (chat.isLoadingHistory || chat.isGenerating) return
        when {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED ->
                viewModel.startVoiceChat()
            needsExplanation() -> prompt = MicPrompt.Rationale
            else -> requestMic()
        }
    }

    fun hangUp() {
        requesting = false
        viewModel.endVoiceChat()
        onExit()
    }
    BackHandler(onBack = ::hangUp)

    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.attachVoiceAudio()
                Lifecycle.Event.ON_STOP -> {
                    requesting = false
                    viewModel.detachVoiceAudio()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.detachVoiceAudio()
        }
    }

    // A new route gets one welcome. Resuming, rotation and ordinary recomposition do not replay it.
    LaunchedEffect(chat.isLoadingHistory, chat.isGenerating, chat.isListening, chat.deletingConversationId) {
        if (!entered && !chat.isLoadingHistory && !chat.isGenerating && !chat.isListening &&
            chat.deletingConversationId == null &&
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) {
            entered = true
            viewModel.startVoiceChat(greet = true)
        }
    }
    LaunchedEffect(voice.requestMic) {
        if (voice.requestMic && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
            viewModel.takeVoiceMicRequest()
        ) begin()
    }

    if (voice.awaitingConsent) {
        AlertDialog(
            onDismissRequest = { viewModel.decideVoiceConsent(false) },
            title = { Text(stringResource(R.string.chat_cloud_title)) },
            text = { Text(stringResource(R.string.voice_chat_consent)) },
            confirmButton = {
                TextButton(onClick = { viewModel.decideVoiceConsent(true) }) {
                    Text(stringResource(R.string.chat_cloud_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.decideVoiceConsent(false) }) {
                    Text(stringResource(R.string.chat_history_delete_cancel))
                }
            },
        )
    }
    prompt?.let { dialog ->
        val settings = dialog == MicPrompt.Settings
        AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text(stringResource(R.string.voice_chat_permission)) },
            text = {
                Text(stringResource(if (settings) R.string.voice_chat_settings_hint else R.string.voice_chat_rationale))
            },
            confirmButton = {
                TextButton(onClick = {
                    prompt = null
                    if (settings) {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null))
                        if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
                    } else requestMic()
                }) {
                    Text(stringResource(if (settings) R.string.voice_chat_settings else R.string.voice_chat_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt = null }) {
                    Text(stringResource(R.string.chat_history_delete_cancel))
                }
            },
        )
    }

    if (compact) {
        com.example.pocketai.desktop.CompactVoice(
            voice, chat.pendingReply?.content, audio.issue?.let { stringResource(it.description()) },
            onSpeak = {
                when (voice.stage) {
                    VoiceStage.Ready, VoiceStage.Muted -> begin()
                    else -> viewModel.finishVoiceTurn()
                }
            },
            onMute = { viewModel.endVoiceChat(muted = true) },
            onExit = ::hangUp,
        )
        return
    }

    VoiceChatScreen(
        engine = chat.selectedEngine,
        voice = voice,
        partialReply = when (voice.stage) {
            VoiceStage.Thinking, VoiceStage.Speaking -> chat.pendingReply?.content
            else -> null
        },
        autoSpeak = true,
        audio = audio,
        speechLevel = { speechLevel.value },
        listeningLevel = viewModel::listeningLevel,
        onOutput = viewModel::selectVoiceOutput,
        onInterruption = viewModel::setVoiceInterruption,
        captions = captions,
        onOrb = {
            when (voice.stage) {
                VoiceStage.Ready, VoiceStage.Muted -> begin()
                else -> viewModel.finishVoiceTurn()
            }
        },
        onMute = {
            if (voice.stage == VoiceStage.Muted) begin() else viewModel.endVoiceChat(muted = true)
        },
        onCaptions = { captions = !captions },
        onExit = ::hangUp,
    )
}
