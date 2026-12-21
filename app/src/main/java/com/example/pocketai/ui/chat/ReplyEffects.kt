package com.example.pocketai.ui.chat

import com.example.pocketai.ui.theme.repeatingMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.example.pocketai.R
import kotlin.math.sin

@Composable
internal fun ThinkingIndicator() {
    val phase by repeatingMotion("thinking", 0f, 6.283185f, 1200)
    val colors = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(34.dp, 20.dp)) {
            repeat(3) { index ->
                val wave = sin(phase - index * 1.3f)
                drawCircle(colors.primary, 3.dp.toPx(),
                    Offset((5 + 10 * index).dp.toPx(), center.y - wave * 3.dp.toPx()),
                    alpha = .68f + .32f * wave)
            }
        }
        Text(stringResource(R.string.voice_chat_thinking), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun Modifier.streamingCursor(layout: () -> TextLayoutResult?): Modifier {
    val alpha by repeatingMotion("cursor", .18f, 1f, 450, reverse = true, still = 1f)
    val tint = MaterialTheme.colorScheme.primary
    return drawWithContent {
        drawContent()
        val text = layout() ?: return@drawWithContent
        val caret = text.getCursorRect(text.layoutInput.text.length)
        val x = caret.left + 3.dp.toPx()
        val half = caret.height * .3f
        drawLine(tint, Offset(x, caret.center.y - half), Offset(x, caret.center.y + half),
            2.dp.toPx(), StrokeCap.Round, alpha = alpha)
    }
}
