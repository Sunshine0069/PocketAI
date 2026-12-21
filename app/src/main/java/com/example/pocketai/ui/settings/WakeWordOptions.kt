package com.example.pocketai.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.data.voice.BackgroundWakeState
import com.example.pocketai.data.voice.WakeResult
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.viewmodel.VoiceSettingsViewModel
import com.example.pocketai.viewmodel.WakeTest

private enum class MicAction { Explain, Settings }
private enum class WakeAction { Enable, Test }

internal tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.hostActivity()
    else -> null
}

@Composable
internal fun WakeWordOptionsRoute(viewModel: VoiceSettingsViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val homeEnabled by viewModel.homeWakeEnabled.collectAsStateWithLifecycle(initialValue = null)
    val background by viewModel.backgroundWake.collectAsStateWithLifecycle()
    val lockScreen by viewModel.lockScreenWake.collectAsStateWithLifecycle()
    val saving by viewModel.wakeSaving.collectAsStateWithLifecycle()
    val saveFailed by viewModel.wakeSaveFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permission = Manifest.permission.RECORD_AUDIO
    var dialog by remember { mutableStateOf<MicAction?>(null) }
    var requesting by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(WakeAction.Test) }

    fun proceed() = when (pending) {
        WakeAction.Enable -> viewModel.setHomeWake(true)
        WakeAction.Test -> viewModel.testWakeWord()
    }

    fun explain() = context.hostActivity()?.shouldShowRequestPermissionRationale(permission) == true

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (requesting && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            when {
                granted -> proceed()
                !explain() -> dialog = MicAction.Settings
                else -> dialog = MicAction.Explain
            }
        }
        requesting = false
    }
    fun ask() {
        requesting = true
        launcher.launch(permission)
    }

    DisposableEffect(lifecycle, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.stopWakeTest()
            if (event == Lifecycle.Event.ON_STOP) requesting = false
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.stopWakeTest()
        }
    }
    fun request(action: WakeAction) {
        pending = action
        when {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED -> proceed()
            explain() -> dialog = MicAction.Explain
            else -> ask()
        }
    }

    WakeWordOptions(
        test = state.wakeTest,
        enabled = !requesting && !state.busy && !state.playing,
        homeEnabled = homeEnabled,
        background = background,
        lockScreen = lockScreen,
        onLockScreen = viewModel::setLockScreenWake,
        onStartBackground = viewModel::startBackgroundWake,
        onStopBackground = viewModel::stopBackgroundWake,
        saving = saving,
        saveFailed = saveFailed,
        onToggle = { if (it) request(WakeAction.Enable) else viewModel.setHomeWake(false) },
        onClick = {
            if (state.wakeTest == WakeTest.Loading || state.wakeTest == WakeTest.Listening) viewModel.stopWakeTest()
            else request(WakeAction.Test)
        },
    )
    dialog?.let { action ->
        val settings = action == MicAction.Settings
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.voice_chat_permission)) },
            text = { Text(stringResource(if (settings) R.string.wake_permission_settings else R.string.wake_permission)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    if (settings) {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null))
                        if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
                    } else ask()
                }) {
                    Text(stringResource(if (settings) R.string.voice_chat_settings else R.string.voice_chat_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.chat_history_delete_cancel)) }
            },
        )
    }
}

@Composable
internal fun WakeWordOptions(
    test: WakeTest = WakeTest.Idle,
    enabled: Boolean = true,
    homeEnabled: Boolean? = false,
    background: BackgroundWakeState = BackgroundWakeState.Off,
    lockScreen: Boolean = false,
    onLockScreen: (Boolean) -> Unit = {},
    onStartBackground: () -> Unit = {},
    onStopBackground: () -> Unit = {},
    saving: Boolean = false,
    saveFailed: Boolean = false,
    onToggle: (Boolean) -> Unit = {},
    onClick: () -> Unit = {},
) {
    val result = (test as? WakeTest.Finished)?.result
    val message = when (test) {
        WakeTest.Idle -> null
        WakeTest.Loading -> R.string.wake_loading
        WakeTest.Listening -> R.string.wake_listening
        is WakeTest.Finished -> when (test.result) {
            WakeResult.DETECTED -> R.string.wake_success
            WakeResult.TIMEOUT -> R.string.wake_timeout
            WakeResult.PERMISSION -> R.string.wake_permission
            WakeResult.MODEL_ERROR -> R.string.wake_model_error
            WakeResult.AUDIO_ERROR -> R.string.wake_audio_error
        }
    }
    val active = test == WakeTest.Loading || test == WakeTest.Listening
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val canToggle = homeEnabled != null && !saving && enabled && !active
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = homeEnabled == true,
                enabled = canToggle,
                role = Role.Switch,
                onValueChange = onToggle,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.wake_switch), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = homeEnabled == true, onCheckedChange = null, enabled = canToggle)
        }
        if (saveFailed) {
            Text(stringResource(R.string.wake_save_error), color = MaterialTheme.colorScheme.error)
        }
        Text(stringResource(R.string.wake_description), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.wake_consent), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        BackgroundWakeOption(
            state = background,
            enabled = enabled && !active,
            onStart = onStartBackground,
            onStop = onStopBackground,
            lockScreen = lockScreen,
            onLockScreen = onLockScreen,
        )
        Text(stringResource(R.string.wake_test_description), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (active) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message != null) {
            Text(
                stringResource(message),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (result == null || result == WakeResult.DETECTED) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(when {
                active -> R.string.wake_stop
                result != null -> R.string.wake_again
                else -> R.string.wake_start
            }))
        }
    }
}

@Preview(name = "唤醒测试", widthDp = 320, showBackground = true)
@Composable
private fun WakePreview() {
    PocketaiTheme {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                WakeWordOptions(homeEnabled = true, background = BackgroundWakeState.Active, lockScreen = true)
                WakeWordOptions(WakeTest.Listening)
                WakeWordOptions(WakeTest.Finished(WakeResult.DETECTED))
            }
        }
    }
}
