package com.example.pocketai.ui.chat

import com.example.pocketai.ui.theme.pressScale
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.example.pocketai.ui.theme.LocalAppearance
import com.example.pocketai.ui.theme.repeatingMotion
import com.example.pocketai.ui.theme.withFeedback
import com.example.pocketai.data.local.MotionMode
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pocketai.R
import com.example.pocketai.ui.Glyph

@Composable
internal fun ChatWelcome(
    draft: String,
    listening: Boolean,
    onVoice: () -> Unit,
    onDraft: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val music = stringResource(R.string.chat_draft_music)
    val web = stringResource(R.string.chat_draft_web)
    val talk = stringResource(R.string.chat_draft_talk)
    val colors = MaterialTheme.colorScheme
    val actions = draft.isBlank() && !listening
    var topics by remember { mutableStateOf(false) }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Portrait(Modifier.size(if (actions) 164.dp else 96.dp))
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.chat_empty_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(when {
                listening -> R.string.chat_voice_listening
                actions -> R.string.chat_empty_subtitle
                draft.startsWith(web) -> R.string.chat_draft_search_hint
                draft == music -> R.string.chat_draft_music_hint
                else -> R.string.chat_empty_draft
            }), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actions) {
            Spacer(Modifier.height(26.dp))
            Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    Action(Glyph.Headphones, R.string.voice_chat_title, colors.primary,
                        Modifier.weight(1f), onVoice)
                    Action(Glyph.Music, R.string.chat_quick_music, colors.tertiary,
                        Modifier.weight(1f)) { onDraft(music) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                    Action(Glyph.Globe, R.string.chat_quick_web, colors.secondary,
                        Modifier.weight(1f)) { onDraft(web) }
                    Action(Glyph.Chat, R.string.chat_quick_talk, colors.primary,
                        Modifier.weight(1f)) { onDraft(talk) }
                }
            }
            TextButton(onClick = { topics = true }) {
                Icon(Glyph.Idea.vector, null, Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text(stringResource(R.string.chat_topics))
            }
        }
    }
    if (topics && actions) {
        AlertDialog(
            onDismissRequest = { topics = false },
            title = { Text(stringResource(R.string.chat_topics)) },
            text = {
                Column {
                    for (id in listOf(R.string.chat_prompt_idea, R.string.chat_prompt_plan, R.string.chat_prompt_write)) {
                        val suggestion = stringResource(id)
                        TextButton(onClick = { topics = false; onDraft(suggestion) }) { Text(suggestion) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { topics = false }) { Text(stringResource(R.string.chat_history_delete_cancel)) }
            },
        )
    }
}

@Composable
private fun Action(icon: Glyph, label: Int, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val presses = remember { MutableInteractionSource() }
    Surface(onClick = withFeedback(onClick), interactionSource = presses,
        modifier = modifier.fillMaxHeight().pressScale(presses), shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLowest, contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .65f))) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(34.dp).background(tint.copy(alpha = .11f), CircleShape), Alignment.Center) {
                Icon(icon.vector, null, Modifier.size(20.dp), tint)
            }
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun Portrait(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val detailed = LocalAppearance.current.motion == MotionMode.Detailed
    val pulse by repeatingMotion("halo", 0f, 1f, 1750, reverse = true)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(colors.primary.copy(alpha = .28f), Color.Transparent)))
            drawCircle(colors.primary.copy(alpha = .24f - pulse * .16f), r * (.87f + pulse * .12f),
                style = Stroke(1.dp.toPx()))
            drawCircle(colors.primary.copy(alpha = .6f), r * .82f, style = Stroke(1.dp.toPx()))
            if (detailed) {
                repeat(12) { index ->
                    val angle = index * .524f + pulse * .35f
                    val point = center + Offset(cos(angle), sin(angle)) * (r * .94f)
                    drawCircle(if (index % 3 == 0) colors.secondary else colors.primary,
                        (1f + .6f * sin(index + pulse * 3f)).dp.toPx(), point, alpha = .7f)
                }
            }
            drawCircle(colors.secondary, 3.dp.toPx(), center + Offset(.69f, -.59f) * r)
            drawCircle(colors.primary, 2.dp.toPx(), center + Offset(-.81f, .35f) * r)
        }
        Image(painterResource(R.drawable.shaniu_portrait), null,
            Modifier.fillMaxSize(.77f).clip(CircleShape).background(colors.primaryContainer))
    }
}
