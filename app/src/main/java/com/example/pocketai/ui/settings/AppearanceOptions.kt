package com.example.pocketai.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.data.local.MotionMode
import com.example.pocketai.data.local.ThemeMode
import com.example.pocketai.ui.theme.*
import com.example.pocketai.viewmodel.AppearanceViewModel

@Composable
internal fun AppearanceOptions(model: AppearanceViewModel = viewModel()) {
    val current = LocalAppearance.current
    val failed by model.saveFailed.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val tick = feedback()
    Text(stringResource(if (failed) R.string.appearance_failed else R.string.appearance_saved),
        style = MaterialTheme.typography.bodyMedium, color = if (failed) colors.error else colors.onSurfaceVariant)
    OptionsCard(R.string.appearance_theme) {
        ThemeMode.entries.forEach { theme ->
            val (label, swatch) = when (theme) {
                ThemeMode.System -> R.string.appearance_system to colors.secondary
                ThemeMode.Light -> R.string.appearance_light to LightColorScheme.primary
                ThemeMode.Dark -> R.string.appearance_dark to DarkColorScheme.primary
            }
            Choice(current.theme == theme, label, swatch) {
                tick()
                model.update { it.copy(theme = theme) }
            }
        }
    }
    OptionsCard(R.string.appearance_motion) {
        MotionMode.entries.forEach { mode ->
            val (label, note) = when (mode) {
                MotionMode.Detailed -> R.string.motion_detail to R.string.motion_detail_info
                MotionMode.Standard -> R.string.motion_normal to R.string.motion_normal_info
                MotionMode.Saver -> R.string.motion_save to R.string.motion_save_info
            }
            Choice(current.motion == mode, label, note = note) {
                tick()
                model.update { it.copy(motion = mode) }
            }
        }
    }
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLowest, contentColor = colors.onSurface) {
        Row(Modifier.fillMaxWidth().toggleable(current.haptics, role = Role.Switch) { enabled ->
            model.update { it.copy(haptics = enabled) }
        }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.appearance_haptic), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.appearance_haptic_note), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            Switch(checked = current.haptics, onCheckedChange = null)
        }
    }
}

@Composable
private fun OptionsCard(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().padding(12.dp).selectableGroup()) {
            Text(stringResource(title), Modifier.padding(6.dp), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Choice(selected: Boolean, label: Int, swatch: Color? = null, note: Int? = null, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .background(if (selected) colors.primaryContainer else Color.Transparent, MaterialTheme.shapes.small)
        .selectable(selected, role = Role.RadioButton, onClick = choose).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (swatch != null) Box(Modifier.size(16.dp).background(swatch, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(stringResource(note), style = MaterialTheme.typography.bodySmall,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        }
        RadioButton(selected, onClick = null)
    }
}
