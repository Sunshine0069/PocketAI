package com.example.pocketai.ui.settings

import com.example.pocketai.desktop.orbStyle
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketai.R
import com.example.pocketai.desktop.FloatingAssistantService
import com.example.pocketai.desktop.VoiceWidget

@Composable
internal fun DesktopOptions() {
    val context = LocalContext.current
    val service = remember(context) { Intent(context, FloatingAssistantService::class.java) }
    val roles = remember(context) { context.getSystemService(RoleManager::class.java) }
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var assistant by remember { mutableStateOf(false) }
    val running by FloatingAssistantService.running.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = Settings.canDrawOverlays(context)
        if (!allowed && running) context.stopService(service)
        assistant = roles?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    }

    fun unavailable() = Toast.makeText(context, R.string.desktop_unavailable, Toast.LENGTH_LONG).show()
    Text(stringResource(R.string.orb_details), style = MaterialTheme.typography.bodySmall)
    Button(onClick = {
        try {
            when {
                running -> context.stopService(service)
                Settings.canDrawOverlays(context) -> context.startForegroundService(service)
                else -> context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")))
            }
        } catch (_: RuntimeException) {
            Toast.makeText(context, R.string.orb_failure, Toast.LENGTH_LONG).show()
        }
    }) {
        Text(stringResource(when {
            running -> R.string.orb_stop
            allowed -> R.string.orb_start
            else -> R.string.orb_grant
        }))
    }
    val scope = rememberCoroutineScope()
    val style by remember(context) { context.orbStyle() }.collectAsStateWithLifecycle(null)
    style?.let { saved ->
        var draft by remember(saved) { mutableStateOf(saved) }
        val commit: () -> Unit = {
            scope.launch {
                try { draft.save(context) } catch (_: java.io.IOException) {
                    draft = saved
                    unavailable()
                }
            }
        }
        Text(stringResource(R.string.orb_size, draft.diameter))
        Slider(value = draft.diameter.toFloat(), valueRange = 48f..96f, steps = 11,
            onValueChange = { draft = draft.copy(diameter = it.roundToInt()) }, onValueChangeFinished = commit)
        Text(stringResource(R.string.orb_opacity, draft.opacity))
        Slider(value = draft.opacity.toFloat(), valueRange = 35f..100f, steps = 12,
            onValueChange = { draft = draft.copy(opacity = it.roundToInt()) }, onValueChangeFinished = commit)
    }
    OutlinedButton(onClick = {
        try {
            val widgets = AppWidgetManager.getInstance(context)
            if (!widgets.isRequestPinAppWidgetSupported ||
                !widgets.requestPinAppWidget(ComponentName(context, VoiceWidget::class.java), null, null)
            ) unavailable()
        } catch (_: RuntimeException) { unavailable() }
    }) { Text(stringResource(R.string.widget_add)) }
    if (roles?.isRoleAvailable(RoleManager.ROLE_ASSISTANT) == true) {
        TextButton(onClick = {
            try {
                context.startActivity(roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
            } catch (_: RuntimeException) { unavailable() }
        }, enabled = !assistant) {
            Text(stringResource(if (assistant) R.string.assist_active else R.string.assist_choose))
        }
    }
    Text(stringResource(R.string.desktop_help), style = MaterialTheme.typography.bodySmall)
}
