package com.example.pocketai.ui.settings

import com.example.pocketai.ui.theme.withFeedback
import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.pocketai.R
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.ui.Glyph
import com.example.pocketai.viewmodel.SettingsUiState

internal enum class SettingsPage(@StringRes val title: Int, val icon: Glyph) {
    Appearance(R.string.appearance_title, Glyph.Pen),
    Engine(R.string.settings_engine_label, Glyph.Settings),
    Cloud(R.string.settings_cloud_keys, Glyph.Cloud),
    Local(R.string.settings_local_model_section, Glyph.Phone),
    Online(R.string.online_title, Glyph.Globe),
    Memory(R.string.memory_title, Glyph.Idea),
    Voice(R.string.settings_voice_audio, Glyph.Sound),
    Songs(R.string.songs_title, Glyph.Music),
    Wake(R.string.wake_title, Glyph.Mic),
    Desktop(R.string.desktop_title, Glyph.Chat),
}

@Composable
internal fun SettingsHome(state: SettingsUiState, open: (SettingsPage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainerLowest)))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Image(painterResource(R.drawable.shaniu_portrait), null,
            Modifier.size(60.dp).clip(CircleShape).background(colors.surfaceContainerLowest))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(if (state.selectedEngine == AiEngineType.LOCAL)
                R.string.chat_local_model else R.string.chat_remote_model),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
    SettingsGroup(R.string.settings_ai_group, listOf(SettingsPage.Engine, SettingsPage.Cloud,
        SettingsPage.Local, SettingsPage.Online, SettingsPage.Memory), state, open)
    SettingsGroup(R.string.settings_assistant_group, listOf(SettingsPage.Voice, SettingsPage.Songs,
        SettingsPage.Wake, SettingsPage.Desktop), state, open)
    SettingsGroup(R.string.settings_personal, listOf(SettingsPage.Appearance), state, open)
    Text(stringResource(R.string.settings_save_hint), style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant)
}

@Composable
private fun SettingsGroup(@StringRes title: Int, pages: List<SettingsPage>,
    state: SettingsUiState, open: (SettingsPage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall,
            color = colors.onSurfaceVariant)
        Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLowest,
            contentColor = colors.onSurface, border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column {
                pages.forEachIndexed { i, page ->
                    val tint = when (page) {
                        SettingsPage.Online, SettingsPage.Desktop, SettingsPage.Cloud -> colors.secondary
                        SettingsPage.Songs, SettingsPage.Memory -> colors.tertiary
                        else -> colors.primary
                    }
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 60.dp), color = colors.outlineVariant.copy(alpha = .5f))
                    Row(Modifier.fillMaxWidth().clickable(onClick = withFeedback { open(page) }).padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(34.dp).background(tint.copy(alpha = .1f), MaterialTheme.shapes.extraSmall),
                            contentAlignment = Alignment.Center) {
                            Icon(page.icon.vector, null, Modifier.size(20.dp), tint)
                        }
                        Text(stringResource(page.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        if (page == SettingsPage.Local && state.isLocalModelBusy) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                        Icon(Glyph.Next.vector, null, Modifier.size(18.dp), colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
