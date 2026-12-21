package com.example.pocketai.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.pocketai.R
import com.example.pocketai.data.voice.BackgroundWakeState
import kotlinx.coroutines.flow.first

private enum class WakePrompt { Explain, Settings }

@Composable
internal fun BackgroundWakeOption(
    state: BackgroundWakeState,
    enabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    lockScreen: Boolean,
    onLockScreen: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permissions = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    var prompt by remember { mutableStateOf<WakePrompt?>(null) }
    var requesting by remember { mutableStateOf(false) }
    var confirmLock by remember(state) { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }

    fun missing() = permissions.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    fun explain(permission: String) =
        context.hostActivity()?.shouldShowRequestPermissionRationale(permission) == true

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (requesting && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            val denied = missing()
            when {
                denied.isEmpty() -> ready = true
                denied.any { !explain(it) } -> prompt = WakePrompt.Settings
                else -> prompt = WakePrompt.Explain
            }
        }
        requesting = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        requesting = false
        ready = false
        confirmLock = false
    }
    if (ready) {
        LaunchedEffect(lifecycle) {
            lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
            if (ready && missing().isEmpty()) onStart()
            ready = false
        }
    }

    val active = state == BackgroundWakeState.Active
    val blocked = state == BackgroundWakeState.Blocked
    val canToggle = active || (enabled && !requesting && !ready && state != BackgroundWakeState.Starting)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(active, enabled = canToggle, role = Role.Switch) {
                if (active) onStop() else prompt = WakePrompt.Explain
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.wake_background), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = active, onCheckedChange = null, enabled = canToggle)
        }
        Text(stringResource(R.string.wake_background_info), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (active) Text(stringResource(R.string.wake_background_active), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary)
        Row(
            Modifier.fillMaxWidth().toggleable(lockScreen, enabled = active, role = Role.Switch) { checked ->
                if (checked) confirmLock = true else onLockScreen(false)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.wake_lock_title),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(checked = lockScreen, onCheckedChange = null, enabled = active)
        }
        Text(
            stringResource(if (lockScreen) R.string.wake_lock_active else R.string.wake_lock_summary),
            style = MaterialTheme.typography.bodyMedium,
            color = if (lockScreen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (blocked || state == BackgroundWakeState.Failed) {
            Text(stringResource(if (blocked) R.string.wake_background_blocked else R.string.wake_background_failed),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (blocked) TextButton(onClick = { prompt = WakePrompt.Settings }) {
                Text(stringResource(R.string.voice_chat_settings))
            }
        }
    }
    if (active && confirmLock) {
        AlertDialog(
            onDismissRequest = { confirmLock = false },
            title = { Text(stringResource(R.string.wake_lock_title)) },
            text = { Text(stringResource(R.string.wake_lock_disclosure)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLock = false
                    onLockScreen(true)
                }) { Text(stringResource(R.string.wake_lock_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLock = false }) { Text(stringResource(R.string.chat_history_delete_cancel)) }
            },
        )
    }
    prompt?.let { action ->
        val settings = action == WakePrompt.Settings
        val needed = missing()
        val rationale = needed.any(::explain)
        AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text(stringResource(R.string.wake_background)) },
            text = {
                Text(stringResource(if (settings) R.string.wake_background_blocked else R.string.wake_background_disclosure))
            },
            confirmButton = {
                TextButton(onClick = {
                    prompt = null
                    when {
                        settings -> {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null))
                            if (intent.resolveActivity(context.packageManager) != null) context.startActivity(intent)
                        }
                        needed.isEmpty() -> ready = true
                        else -> {
                            requesting = true
                            launcher.launch(needed.toTypedArray())
                        }
                    }
                }) {
                    Text(stringResource(when {
                        settings -> R.string.voice_chat_settings
                        rationale -> R.string.voice_chat_continue
                        else -> R.string.wake_background_enable
                    }))
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt = null }) { Text(stringResource(R.string.chat_history_delete_cancel)) }
            },
        )
    }
}
