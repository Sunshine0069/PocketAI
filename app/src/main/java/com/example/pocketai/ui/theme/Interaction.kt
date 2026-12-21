package com.example.pocketai.ui.theme

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.example.pocketai.data.local.MotionMode

@Composable
internal fun feedback(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalAppearance.current.haptics
    return remember(view, enabled) {
        { if (enabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }
}

@Composable
internal fun withFeedback(action: () -> Unit): () -> Unit {
    val tick = feedback()
    return { tick(); action() }
}

// Animate only the new content. The outgoing voice/chat route releases its audio immediately.
@Composable
internal fun Modifier.enterPage(page: Any?, message: Boolean = false): Modifier {
    val mode = LocalAppearance.current.motion
    val enabled = mode != MotionMode.Saver && (!message || mode == MotionMode.Detailed)
    val progress = remember(page) { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(progress, enabled) {
        if (enabled) progress.animateTo(1f, tween(if (message) 180 else if (mode == MotionMode.Detailed) 240 else 150))
        else progress.snapTo(1f)
    }
    if (!enabled) return this
    return graphicsLayer {
        alpha = progress.value
        if (mode == MotionMode.Detailed) translationY = 12.dp.toPx() * (1f - progress.value)
    }
}

@Composable
internal fun repeatingMotion(
    label: String,
    start: Float,
    end: Float,
    duration: Int,
    reverse: Boolean = false,
    still: Float = start,
): State<Float> {
    if (LocalAppearance.current.motion == MotionMode.Saver) return rememberUpdatedState(still)
    return rememberInfiniteTransition(label = label).animateFloat(
        start, end, infiniteRepeatable(
            tween(duration, easing = if (reverse) FastOutSlowInEasing else LinearEasing),
            if (reverse) RepeatMode.Reverse else RepeatMode.Restart,
        ), label = label,
    )
}

@Composable
internal fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val mode = LocalAppearance.current.motion
    if (mode == MotionMode.Saver) return this
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (!pressed) 1f else if (mode == MotionMode.Detailed) .93f else .97f,
        tween(120), label = "press",
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun Modifier.themeTransition(): Modifier {
    if (LocalAppearance.current.motion == MotionMode.Saver) return this
    val dark = MaterialTheme.colorScheme.surface == DarkColorScheme.surface
    val fraction by animateFloatAsState(if (dark) 1f else 0f, tween(300), label = "theme")
    // Fade the previous surface away without composing a second copy of the active screen.
    val previous = if (dark) LightColorScheme.surface else DarkColorScheme.surface
    return drawWithContent {
        drawContent()
        val remaining = if (dark) 1f - fraction else fraction
        if (remaining > 0f) drawRect(previous, alpha = remaining * .5f)
    }
}
