package com.example.pocketai.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.model.VoiceProfile
import com.example.pocketai.ui.chat.speechErrorMessage
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.viewmodel.VoiceSettingsState
import com.example.pocketai.viewmodel.VoiceSettingsViewModel

@Composable
internal fun VoiceOptionsRoute(viewModel: VoiceSettingsViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.stop()
        }
    }
    VoiceOptions(state, viewModel::listen, viewModel::stop, viewModel::save, viewModel::clear)
}

@Composable
private fun VoiceProfile.label() = stringResource(when (this) {
    VoiceProfile.SOFT -> R.string.voice_soft
    VoiceProfile.SYSTEM -> R.string.voice_system
    VoiceProfile.SERENA -> R.string.voice_serena
    VoiceProfile.CHERRY -> R.string.voice_cherry
})

@Composable
private fun VoiceOptions(
    state: VoiceSettingsState,
    listen: (VoiceProfile, String, String) -> Unit,
    stop: () -> Unit,
    save: (VoiceProfile, String) -> Unit,
    clear: () -> Unit,
) {
    var profile by remember(state.revision) { mutableStateOf(state.active) }
    // Never put a typed key into saved instance state or the persisted UI state.
    var key by remember(state.revision) { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val sample = stringResource(R.string.voice_sample)
    val available = !state.busy && (!profile.isCloud || state.hasKey || key.isNotBlank())
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.voice_active_profile, state.active.label()),
            style = MaterialTheme.typography.titleSmall)
        VoiceProfile.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { item ->
                    FilterChip(
                        modifier = Modifier.weight(1f),
                        selected = profile == item,
                        enabled = !state.busy,
                        onClick = {
                            stop()
                            if (!item.isCloud) key = ""
                            profile = item
                        },
                        label = { Text(item.label()) },
                    )
                }
            }
        }
        Text(
            stringResource(if (profile.isCloud) R.string.voice_cloud_note else R.string.voice_device_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (profile.isCloud) {
            OutlinedTextField(
                modifier = Modifier.fillMaxWidth(),
                value = key,
                onValueChange = { key = it },
                label = { Text(stringResource(R.string.voice_cloud_key)) },
                supportingText = {
                    Text(stringResource(if (state.hasKey) R.string.voice_cloud_saved else R.string.voice_cloud_needed))
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !state.busy && !state.playing,
            )
        }
        if (state.storageError) Text(stringResource(R.string.voice_save_failed), color = MaterialTheme.colorScheme.error)
        state.failure?.let { Text(speechErrorMessage(it), color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { if (state.playing) stop() else listen(profile, key, sample) },
                enabled = available,
            ) {
                Text(stringResource(if (state.playing) R.string.voice_preview_stop else R.string.voice_preview))
            }
            Button(
                onClick = { save(profile, key) },
                enabled = available && !state.playing && (profile != state.active || key.isNotBlank()),
            ) {
                Text(stringResource(if (profile.isCloud) R.string.voice_apply_cloud else R.string.voice_apply))
            }
        }
        if (state.hasKey) {
            TextButton(enabled = !state.busy, onClick = { stop(); confirm = true }) {
                Text(stringResource(R.string.voice_delete_key), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.voice_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; clear() }) { Text(stringResource(R.string.voice_delete_key)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.settings_local_model_cancel)) }
            },
        )
    }
}

@Preview(widthDp = 320, showBackground = true)
@Composable
private fun CloudVoicePreview() {
    PocketaiTheme {
        Surface {
            Column(Modifier.padding(16.dp)) {
                VoiceOptions(VoiceSettingsState(VoiceProfile.SERENA, hasKey = true, busy = false),
                    { _, _, _ -> }, {}, { _, _ -> }, {})
            }
        }
    }
}
