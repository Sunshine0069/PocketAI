package com.example.pocketai.ui.voice

import com.example.pocketai.ui.theme.repeatingMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.example.pocketai.viewmodel.VoiceStage
import kotlin.math.abs
import kotlin.math.sin

internal fun ColorScheme.voiceAccent(stage: VoiceStage, singing: Boolean, failed: Boolean) = when {
    stage == VoiceStage.Muted -> onSurfaceVariant
    failed -> error
    singing -> tertiary
    stage == VoiceStage.Listening -> secondary
    stage == VoiceStage.Thinking -> tertiary
    else -> primary
}

@Composable
internal fun VoiceWave(stage: VoiceStage, accent: Color, singing: Boolean, level: () -> Float) {
    val active = stage == VoiceStage.Listening || stage == VoiceStage.Speaking
    val phase by repeatingMotion("wave", 0f, 6.283185f, if (singing) 800 else 1600)
    Canvas(Modifier.width(156.dp).height(28.dp)) {
        val signal = if (active) level().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f } else 0f
        val t = phase
        for (i in -15..15) {
            val envelope = 1f - abs(i) / 16f
            val beat = abs(sin(t * 2f + i * .51f))
            val amplitude = if (active) .12f + .88f * signal else .26f
            val half = 1.3.dp.toPx() + size.height * .43f * envelope * amplitude * (.24f + .76f * beat)
            val x = center.x + i * size.width / 32
            drawLine(accent, Offset(x, center.y - half), Offset(x, center.y + half),
                2.5.dp.toPx(), StrokeCap.Round, alpha = .32f + .68f * envelope)
        }
    }
}
