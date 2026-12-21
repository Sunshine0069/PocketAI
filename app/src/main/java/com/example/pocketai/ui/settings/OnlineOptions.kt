package com.example.pocketai.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.viewmodel.OnlineSettingsViewModel

@Composable
internal fun OnlineOptionsRoute(keyDraft: MutableState<String>, model: OnlineSettingsViewModel = viewModel()) {
    val enabled by model.enabled.collectAsStateWithLifecycle()
    val hasKey by model.hasKey.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val style = MaterialTheme.typography.bodySmall
    Text(stringResource(R.string.online_details), style = style)
    Row(
        Modifier.fillMaxWidth().toggleable(enabled, !busy, Role.Switch, onValueChange = model::toggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.online_enable), Modifier.weight(1f))
        Switch(checked = enabled, onCheckedChange = null, enabled = !busy)
    }
    if (enabled) {
        var key by keyDraft
        Text(stringResource(R.string.online_examples), style = style)
        Text(stringResource(R.string.online_search), style = style)
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            label = { Text(stringResource(if (hasKey) R.string.online_replace else R.string.online_key)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        Row {
            Button(onClick = {
                model.saveKey(key.trim())
                key = ""
            }, enabled = !busy && key.isNotBlank()) { Text(stringResource(R.string.online_save)) }
            if (hasKey) {
                TextButton(onClick = {
                    key = ""
                    model.saveKey("")
                }, enabled = !busy) { Text(stringResource(R.string.online_clear)) }
            }
        }
    }
    if (failed) Text(stringResource(R.string.online_failed), color = MaterialTheme.colorScheme.error)
}
