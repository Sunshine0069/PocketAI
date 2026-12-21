package com.example.pocketai.ui.voice

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.pocketai.R
import com.example.pocketai.viewmodel.VoiceStage
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun VoiceOrb(
    stage: VoiceStage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expression: XiaoYueExpression = XiaoYueExpression.Gentle,
    speechLevel: () -> Float = { 0f },
) {
    val muted = stage == VoiceStage.Muted
    val thinking = stage == VoiceStage.Thinking
    val action = stringResource(when (stage) {
        VoiceStage.Ready -> R.string.voice_chat_ready
        VoiceStage.Listening -> R.string.voice_chat_finish_listening
        VoiceStage.Thinking, VoiceStage.Speaking, VoiceStage.Resuming -> R.string.voice_chat_interrupt
        VoiceStage.Muted -> R.string.voice_chat_unmute
    })
    val resources = LocalContext.current.resources
    val preview = LocalInspectionMode.current
    fun decode() = BitmapFactory.decodeResource(resources, R.drawable.sn, BitmapFactory.Options().apply {
        inScaled = false
        inSampleSize = 2
    })?.asImageBitmap()
    val decoded = remember(resources) { androidx.compose.runtime.mutableStateOf(preview) }
    val portrait = if (preview) {
        remember(resources) { androidx.compose.runtime.mutableStateOf(decode()) }
    } else produceState<ImageBitmap?>(null, resources) {
        value = withContext(Dispatchers.IO) { decode() }
        decoded.value = true
    }
    val animator = remember { ShanNiuPortrait() }
    val happy = animateFloatAsState(if (expression == XiaoYueExpression.Happy) 1f else 0f, tween(280), label = "smile")
    val caring = animateFloatAsState(if (expression == XiaoYueExpression.Caring) 1f else 0f, tween(300), label = "brows")
    val shy = animateFloatAsState(if (expression == XiaoYueExpression.Shy) 1f else 0f, tween(360), label = "blush")
    val input = rememberUpdatedState(speechLevel)
    // Keep audio updates out of composition and stop sampling immediately on playback exit.
    val mouth = if (!preview && stage == VoiceStage.Speaking) produceState(0f) {
        var previous = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                value = nextMouthLevel(value, input.value(), now - previous)
                previous = now
            }
        }
    } else null
    val fallback = remember { lazy { XiaoYuePortrait() } }
    val tilt = animateFloatAsState(
        targetValue = when {
            stage == VoiceStage.Listening -> -6f
            thinking -> 6f
            expression == XiaoYueExpression.Shy -> -5f
            expression == XiaoYueExpression.Caring -> 3f
            else -> -1f
        },
        animationSpec = tween(360),
        label = "head tilt",
    )
    val transition = if (muted) null else rememberInfiniteTransition(label = "voice orb")
    val clock = transition?.animateFloat(
        initialValue = 0f, targetValue = FACE_CYCLE_MS.toFloat(),
        animationSpec = infiniteRepeatable(tween(FACE_CYCLE_MS, easing = LinearEasing)),
        label = "breathing and blinking",
    )
    val phase = transition?.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(when (stage) {
                VoiceStage.Ready -> 4600
                VoiceStage.Thinking -> 2100
                else -> 3200
            }, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "voice phase",
    )
    val accent = if (muted) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = action }
            .drawWithCache {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.37f
                val mask = Path().apply { addOval(Rect(center, radius * 1.13f)) }
                val rim = Stroke(1.dp.toPx())
                val aura = Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.45f), accent.copy(alpha = 0.18f), Color.Transparent),
                    center, size.minDimension / 2,
                )

                onDrawBehind {
                    // Read the animated value only during drawing. A muted orb stays still.
                    val t = phase?.value ?: 0f
                    val pulse = sin(t)
                    drawCircle(aura)
                    drawCircle(accent.copy(alpha = 0.16f), radius * (1.31f + pulse * 0.04f), style = rim)
                    drawCircle(accent.copy(alpha = 0.32f), radius * (1.22f + pulse * 0.05f), style = rim)
                    rotate(if (thinking) t * 180f / PI.toFloat() else pulse * 11f) {
                        drawCircle(accent, radius * 0.042f, center + Offset(-0.88f, -0.88f) * radius)
                        drawCircle(
                            if (muted) accent else Color(0xFFD598A2),
                            radius * 0.057f, center + Offset(0.99f, 0.81f) * radius,
                        )
                    }
                    val level = if (stage == VoiceStage.Speaking) speechLevel().coerceIn(0f, 1f) else 0f
                    val image = portrait.value
                    if (image == null) {
                        if (decoded.value) fallback.value.draw(
                            this, stage, expression, clock?.value ?: 0f, tilt.value, level,
                        )
                    } else {
                        val r = radius * 1.13f
                        drawCircle(Color.White, r + 2.dp.toPx())
                        val pose = shanNiuPose(
                            stage, clock?.value ?: 0f, mouth?.value ?: level,
                            happy.value, caring.value, shy.value,
                        )
                        clipPath(mask) {
                            animator.draw(this, image, r, if (muted) 0f else tilt.value * 0.35f, pose)
                        }
                        drawCircle(accent.copy(alpha = 0.42f), r, style = rim)
                        if (stage == VoiceStage.Speaking || stage == VoiceStage.Listening) {
                            val base = center + Offset(0f, r * 0.89f)
                            val height = radius * 0.145f
                            drawLine(Color(0xFF841C39), base - Offset(height * 1.9f, 0f),
                                base + Offset(height * 1.9f, 0f), height * 2, StrokeCap.Round)
                            for (i in -4..4) {
                                val x = base + Offset(i * height * 0.49f, 0f)
                                val volume = if (stage == VoiceStage.Listening) 0.32f else level
                                val half = height * (0.10f + volume * 0.63f * abs(sin(t * 4 + i * 0.9f)))
                                drawLine(Color.White, x - Offset(0f, half), x + Offset(0f, half),
                                    height * 0.17f, StrokeCap.Round)
                            }
                        }
                    }
                }
            },
    )
}

@Preview(name = "傻妞 · 开心、关心、害羞", device = "spec:width=900dp,height=300dp,dpi=160", showBackground = true)
@Composable
private fun ExpressionPreview() {
    Row {
        VoiceOrb(VoiceStage.Speaking, {}, Modifier.size(300.dp), XiaoYueExpression.Happy) { 0.86f }
        VoiceOrb(VoiceStage.Listening, {}, Modifier.size(300.dp), XiaoYueExpression.Caring)
        VoiceOrb(VoiceStage.Speaking, {}, Modifier.size(300.dp), XiaoYueExpression.Shy) { 0.24f }
    }
}

@Preview(name = "傻妞 · 闭眼与说话", device = "spec:width=960dp,height=480dp,dpi=160", showBackground = true)
@Composable
private fun ExpressionDetailPreview() {
    Row {
        VoiceOrb(VoiceStage.Muted, {}, Modifier.size(480.dp))
        VoiceOrb(VoiceStage.Speaking, {}, Modifier.size(480.dp)) { 0.72f }
    }
}
