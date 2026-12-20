package com.example.pocketai.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.pocketai.R
import com.example.pocketai.model.AudioIssue
import com.example.pocketai.model.VoiceAudio
import com.example.pocketai.model.VoiceOutput
import com.example.pocketai.ui.Glyph
import com.example.pocketai.ui.theme.PocketaiTheme

private fun VoiceOutput.label() = when (this) {
    VoiceOutput.AUTO -> R.string.voice_output_auto
    VoiceOutput.SPEAKER -> R.string.voice_output_speaker
    VoiceOutput.EARPIECE -> R.string.voice_output_earpiece
    VoiceOutput.BLUETOOTH -> R.string.voice_output_bluetooth
    VoiceOutput.WIRED -> R.string.voice_output_wired
}

internal fun AudioIssue.description() = when (this) {
    AudioIssue.DISCONNECTED -> R.string.voice_audio_disconnect
    AudioIssue.ROUTING -> R.string.voice_audio_routing
    AudioIssue.FOCUS -> R.string.voice_audio_focus
    AudioIssue.DETECTION -> R.string.voice_audio_detection
    AudioIssue.ECHO -> R.string.voice_audio_echo
}

@Composable
internal fun VoiceAudioControls(
    audio: VoiceAudio,
    onOutput: (VoiceOutput) -> Unit,
    onInterruption: (Boolean, Boolean) -> Unit,
) {
    var choosing by remember { mutableStateOf(false) }
    var chooseInterruption by remember { mutableStateOf(false) }
    val output = audio.current ?: audio.selection.resolve(audio.outputs) ?: VoiceOutput.AUTO
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        TextButton(onClick = { choosing = true }) {
            val icon = when {
                output.headset -> Glyph.Headphones
                output == VoiceOutput.EARPIECE -> Glyph.Phone
                else -> Glyph.Sound
            }
            Icon(icon.vector, stringResource(R.string.voice_output_title), Modifier.size(19.dp))
            Text(
                stringResource(if (audio.switching) R.string.voice_output_switching else output.label()),
                Modifier.padding(start = 6.dp),
            )
        }
        Row(
            Modifier.toggleable(
                value = audio.interruptEnabled,
                role = Role.Switch,
                onValueChange = { enabled ->
                    if (enabled) chooseInterruption = true else onInterruption(false, false)
                },
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.voice_interrupt_toggle), style = MaterialTheme.typography.labelLarge)
            Switch(checked = audio.interruptEnabled, onCheckedChange = null)
        }
    }
    if (chooseInterruption) {
        AlertDialog(
            onDismissRequest = { chooseInterruption = false },
            title = { Text(stringResource(R.string.voice_opening_title)) },
            text = { Text(stringResource(R.string.voice_opening_explain)) },
            confirmButton = {
                TextButton(onClick = {
                    chooseInterruption = false
                    onInterruption(true, true)
                }) { Text(stringResource(R.string.voice_opening_allow)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    chooseInterruption = false
                    onInterruption(true, false)
                }) { Text(stringResource(R.string.voice_opening_local)) }
            },
        )
    }
    if (choosing) {
        VoiceOutputDialog(audio, onDismiss = { choosing = false }) {
            choosing = false
            onOutput(it)
        }
    }
}

@Composable
private fun VoiceOutputDialog(
    audio: VoiceAudio,
    onDismiss: () -> Unit,
    onSelect: (VoiceOutput) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.voice_output_title)) },
        text = {
            VoiceOutputOptions(audio, onSelect)
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.chat_history_delete_cancel)) }
        },
    )
}

@Composable
private fun VoiceOutputOptions(audio: VoiceAudio, onSelect: (VoiceOutput) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text(stringResource(R.string.voice_output_hint), style = MaterialTheme.typography.bodyMedium)
        VoiceOutput.entries.filter { it == VoiceOutput.AUTO || it in audio.outputs }.forEach { option ->
            val selected = option == audio.selection
            Row(
                Modifier.fillMaxWidth().selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = { onSelect(option) },
                ).padding(vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected, onClick = null)
                Text(stringResource(option.label()))
            }
        }
    }
}

@Preview(widthDp = 320, showBackground = true)
@Composable
private fun VoiceOutputPreview() {
    PocketaiTheme {
        androidx.compose.material3.Surface {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(R.string.voice_output_title), style = MaterialTheme.typography.titleLarge)
                VoiceOutputOptions(
                    VoiceAudio(outputs = setOf(VoiceOutput.SPEAKER, VoiceOutput.EARPIECE, VoiceOutput.BLUETOOTH)),
                ) {}
            }
        }
    }
}
