package com.example.pocketai.ui.voice

import com.example.pocketai.ui.theme.withFeedback
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.pocketai.R
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.VoiceAudio
import com.example.pocketai.model.VoiceOutput
import com.example.pocketai.ui.Glyph
import com.example.pocketai.ui.PocketAction
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.ui.chat.aiErrorMessage
import com.example.pocketai.ui.chat.speechErrorMessage
import com.example.pocketai.ui.chat.voiceErrorMessage
import com.example.pocketai.viewmodel.VoiceStage
import com.example.pocketai.viewmodel.VoiceState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceChatScreen(
    engine: AiEngineType,
    voice: VoiceState,
    captions: Boolean,
    onOrb: () -> Unit,
    onMute: () -> Unit,
    onCaptions: () -> Unit,
    onExit: () -> Unit,
    partialReply: String? = null,
    autoSpeak: Boolean = true,
    audio: VoiceAudio = VoiceAudio(),
    onOutput: (VoiceOutput) -> Unit = {},
    onInterruption: (Boolean, Boolean) -> Unit = { _, _ -> },
    listeningLevel: () -> Float = { 0f },
    speechLevel: () -> Float = { 0f },
) {
    val colors = MaterialTheme.colorScheme
    val stage = voice.stage
    val muted = stage == VoiceStage.Muted
    val status = if (voice.greeting) R.string.voice_chat_welcome else when (stage) {
        VoiceStage.Ready -> R.string.voice_chat_ready
        VoiceStage.Listening -> when {
            voice.capturing -> R.string.voice_opening_capture
            voice.recognizingOpening -> R.string.voice_opening_processing
            voice.repeatOpening -> R.string.voice_opening_repeat
            else -> R.string.voice_chat_listening
        }
        VoiceStage.Thinking -> if (voice.answer.isEmpty()) R.string.voice_chat_thinking else R.string.voice_chat_preparing
        VoiceStage.Speaking -> when {
            voice.answer.startsWith("♫ 《") -> R.string.voice_chat_singing
            "\n\n♫ " in voice.answer -> R.string.voice_chat_humming
            else -> R.string.voice_chat_speaking
        }
        VoiceStage.Resuming -> R.string.voice_chat_resuming
        VoiceStage.Muted -> R.string.voice_chat_muted
    }
    val error = audio.issue?.let { stringResource(it.description()) }
        ?: if (voice.greetingFailed) stringResource(R.string.voice_chat_welcome_error) else null
        ?: voice.inputError?.let { voiceErrorMessage(it) }
        ?: voice.outputError?.let { speechErrorMessage(it) }
        ?: voice.aiError?.let { aiErrorMessage(it) }
    val answer = partialReply ?: voice.answer
    val expression = expressionFor(stage, voice.question, answer)
    val singing = expression == XiaoYueExpression.Singing
    val visualStage = if (voice.greeting && stage == VoiceStage.Thinking) VoiceStage.Ready else stage
    val accent = colors.voiceAccent(visualStage, singing, error != null)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val caption = when {
        muted -> stringResource(R.string.voice_chat_unmute_hint)
        voice.repeatOpening && !audio.keepOpening -> stringResource(R.string.voice_opening_unsupported)
        !captions -> ""
        voice.greeting -> stringResource(R.string.voice_chat_greeting)
        answer.isNotEmpty() -> stringResource(R.string.voice_chat_answer, answer)
        voice.question.isNotEmpty() -> stringResource(R.string.voice_chat_question, voice.question)
        else -> ""
    }
    Scaffold(
        containerColor = colors.surface,
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = { PocketAction(Glyph.Back, R.string.chat_history_back, onExit) },
                title = {
                    Text(stringResource(R.string.voice_chat_title), style = MaterialTheme.typography.titleMedium)
                },
                actions = {
                    Text(
                        stringResource(if (autoSpeak || voice.greeting) R.string.voice_chat_auto else R.string.voice_chat_text),
                        modifier = Modifier.padding(end = 12.dp)
                            .background(colors.primaryContainer, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        color = colors.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
            )
        },
    ) { padding ->
        val background = Brush.verticalGradient(listOf(
            colors.surface, accent.copy(alpha = .11f), colors.surface,
        ))
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding).background(background), contentAlignment = Alignment.Center) {
            val compact = maxHeight < 610.dp
            val orbSize = (maxHeight * when { expanded && captions -> .26f; compact -> .32f; else -> .40f })
                .coerceIn(148.dp, 352.dp).coerceAtMost(maxWidth)
            Column(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.voice_chat_name), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val local = engine == AiEngineType.LOCAL
                    Icon(
                        if (local) Glyph.Phone.vector else Glyph.Cloud.vector,
                        null, Modifier.size(17.dp), colors.onSurfaceVariant,
                    )
                    Text(
                        stringResource(if (local) R.string.chat_local_model else R.string.chat_remote_model),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                VoiceOrb(
                    stage, onOrb, Modifier.size(orbSize),
                    expression = expression,
                    accent = accent,
                    listeningLevel = listeningLevel,
                    speechLevel = speechLevel,
                )
                Text(
                    stringResource(status),
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                )
                if (!muted && error == null) {
                    VoiceWave(visualStage, accent, singing, if (stage == VoiceStage.Listening) listeningLevel else speechLevel)
                } else Spacer(Modifier.height(8.dp))
                if (error != null) {
                    Text(error, Modifier.padding(horizontal = 20.dp), color = colors.error,
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                val scroll = rememberScrollState()
                LaunchedEffect(caption, scroll.maxValue) {
                    if (partialReply != null || voice.question.isNotEmpty() && answer.isEmpty()) {
                        scroll.scrollTo(scroll.maxValue)
                    } else if (answer.isEmpty()) scroll.scrollTo(0)
                }
                if (caption.isNotEmpty() && (error == null || answer.isNotEmpty())) {
                    Surface(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = colors.surfaceContainerLowest.copy(alpha = .87f),
                        border = BorderStroke(1.dp, accent.copy(alpha = .25f)),
                        shadowElevation = 2.dp,
                    ) {
                        Text(
                            text = caption,
                            modifier = Modifier.clickable(
                                onClickLabel = stringResource(if (expanded) R.string.voice_collapse else R.string.voice_expand),
                            ) { expanded = !expanded }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .heightIn(max = if (expanded) 210.dp else 80.dp).verticalScroll(scroll),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.weight(1.5f))
                if (autoSpeak) VoiceAudioControls(audio, onOutput, onInterruption)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VoiceControl(
                        glyph = if (muted) Glyph.MicOff else Glyph.Mic,
                        label = if (muted) R.string.voice_chat_unmute else R.string.voice_chat_mute,
                        active = muted,
                        onClick = onMute,
                        modifier = Modifier.weight(1f),
                    )
                    VoiceControl(
                        glyph = Glyph.HangUp,
                        label = R.string.voice_chat_end,
                        endCall = true,
                        onClick = onExit,
                        modifier = Modifier.weight(1f),
                    )
                    VoiceControl(
                        glyph = Glyph.Captions,
                        label = if (captions) R.string.voice_chat_captions_on else R.string.voice_chat_captions_off,
                        active = captions,
                        onClick = onCaptions,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    stringResource(when {
                        voice.greeting -> R.string.voice_chat_skip
                        stage == VoiceStage.Ready || voice.repeatOpening -> R.string.voice_chat_notice
                        autoSpeak && audio.keepOpening -> R.string.voice_opening_hint
                        autoSpeak && audio.interruptEnabled -> R.string.voice_interrupt_hint
                        autoSpeak && stage == VoiceStage.Speaking -> R.string.voice_interrupt_off_hint
                        else -> R.string.voice_chat_notice
                    }),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VoiceControl(
    glyph: Glyph,
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    endCall: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val (background, tint) = when {
        endCall -> colors.primary to colors.onPrimary
        active -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.surfaceContainerHigh to colors.onSurface
    }
    Column(
        modifier = modifier.clip(MaterialTheme.shapes.large).clickable(role = Role.Button, onClick = withFeedback(onClick))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(66.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(if (endCall) 66.dp else 54.dp).background(background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(glyph.vector, null, Modifier.size(if (endCall) 32.dp else 24.dp), tint)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Preview(name = "傻妞 · 开场白", device = "spec:width=390dp,height=844dp,dpi=160")
@Composable
private fun VoiceGreetingPreview() {
    PocketaiTheme {
        VoiceChatScreen(
            AiEngineType.REMOTE, VoiceState(VoiceStage.Speaking, greeting = true),
            true, {}, {}, {}, {}, speechLevel = { 0.8f },
        )
    }
}

@Preview(name = "语音聊天", device = "spec:width=390dp,height=844dp,dpi=160")
@Composable
private fun VoiceReadyPreview() {
    PocketaiTheme { VoiceChatScreen(AiEngineType.REMOTE, VoiceState(), true, {}, {}, {}, {}) }
}

@Preview(name = "语音回答 · 深色", device = "spec:width=360dp,height=740dp,dpi=160", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceSpeakingPreview() {
    PocketaiTheme {
        VoiceChatScreen(
            AiEngineType.LOCAL, VoiceState(VoiceStage.Speaking, answer = "辛苦啦。要不要听个轻松的小故事？"),
            true, {}, {}, {}, {},
            audio = VoiceAudio(current = VoiceOutput.BLUETOOTH, interruptEnabled = true, keepOpening = true),
            speechLevel = { 0.65f },
        )
    }
}

@Preview(name = "聆听状态", device = "spec:width=360dp,height=740dp,dpi=160")
@Composable
private fun VoiceListeningDemoPreview() {
    PocketaiTheme { VoiceChatScreen(AiEngineType.LOCAL, VoiceState(VoiceStage.Listening, question = "今天想聊聊旅行。"), true, {}, {}, {}, {}) }
}

@Preview(name = "打断首句 · 兼容回退", device = "spec:width=320dp,height=600dp,dpi=160")
@Composable
private fun OpeningRetryPreview() {
    PocketaiTheme {
        VoiceChatScreen(
            AiEngineType.REMOTE, VoiceState(VoiceStage.Listening, repeatOpening = true),
            true, {}, {}, {}, {},
            audio = VoiceAudio(current = VoiceOutput.EARPIECE, interruptEnabled = true),
        )
    }
}

@Preview(name = "思考状态", device = "spec:width=360dp,height=740dp,dpi=160")
@Composable
private fun VoiceThinkingPreview() {
    PocketaiTheme { VoiceChatScreen(AiEngineType.REMOTE, VoiceState(VoiceStage.Thinking, question = "推荐一条散步路线吧。"), true, {}, {}, {}, {}) }
}

@Preview(name = "语音聊天 · 小屏", device = "spec:width=320dp,height=600dp,dpi=160")
@Composable
private fun VoiceMutedPreview() {
    PocketaiTheme { VoiceChatScreen(AiEngineType.REMOTE, VoiceState(VoiceStage.Muted), false, {}, {}, {}, {}) }
}
