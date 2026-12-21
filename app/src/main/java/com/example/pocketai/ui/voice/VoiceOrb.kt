package com.example.pocketai.ui.voice

import com.example.pocketai.ui.theme.LocalAppearance
import com.example.pocketai.ui.theme.feedback
import com.example.pocketai.data.local.MotionMode
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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
import androidx.compose.ui.geometry.Size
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
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun VoiceOrb(
    stage: VoiceStage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expression: XiaoYueExpression = XiaoYueExpression.Gentle,
    accent: Color = MaterialTheme.colorScheme.voiceAccent(stage, expression == XiaoYueExpression.Singing, false),
    listeningLevel: () -> Float = { 0f },
    speechLevel: () -> Float = { 0f },
) {
    val mode = LocalAppearance.current.motion
    val saver = mode == MotionMode.Saver
    val tick = feedback()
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
    val singing = expression == XiaoYueExpression.Singing
    val scope = rememberCoroutineScope()
    val tap = remember { Animatable(0f) }
    val musical = animateFloatAsState(if (singing) 1f else 0f, tween(320), label = "singing")
    val curious = expression == XiaoYueExpression.Curious
    val curiosity = animateFloatAsState(if (curious) 1f else 0f, tween(260), label = "curiosity")
    val happy = animateFloatAsState(if (singing || expression == XiaoYueExpression.Happy) 1f else 0f, tween(280), label = "smile")
    val caring = animateFloatAsState(if (expression == XiaoYueExpression.Caring) 1f else 0f, tween(300), label = "brows")
    val shy = animateFloatAsState(if (expression == XiaoYueExpression.Shy) 1f else 0f, tween(360), label = "blush")
    val input = rememberUpdatedState(speechLevel)
    // Keep audio updates out of composition and stop sampling immediately on playback exit.
    val mouth = if (!preview && !saver && stage == VoiceStage.Speaking) produceState(0f) {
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
            curious -> 9f
            stage == VoiceStage.Listening -> -8f
            thinking -> 6f
            singing -> -3f
            expression == XiaoYueExpression.Shy -> -5f
            expression == XiaoYueExpression.Caring -> 3f
            else -> -1f
        },
        animationSpec = tween(360),
        label = "head tilt",
    )
    val transition = if (muted || saver) null else rememberInfiniteTransition(label = "voice orb")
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
    val glint = MaterialTheme.colorScheme.secondary
    Box(
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Button) {
                tick()
                if (!saver) scope.launch {
                    tap.animateTo(1f, tween(95))
                    tap.animateTo(0f, tween(330))
                }
                onClick()
            }
            .semantics { contentDescription = action }
            .drawWithCache {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension * 0.37f
                val mask = Path().apply { addOval(Rect(center, radius * 1.13f)) }
                val rim = Stroke(1.dp.toPx())
                val highlight = Brush.sweepGradient(
                    listOf(accent, glint, accent.copy(alpha = .4f), accent), center
                )
                val orbit = radius * 1.245f
                val arcOrigin = center - Offset(orbit, orbit)
                val arcSize = Size(orbit * 2, orbit * 2)
                val track = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                val trim = Stroke(radius * .018f)
                val sides = intArrayOf(-1, 1)
                val aura = Brush.radialGradient(
                    listOf(accent.copy(alpha = 0.45f), accent.copy(alpha = 0.18f), Color.Transparent),
                    center, size.minDimension / 2,
                )

                onDrawBehind {
                    // Read the animated value only during drawing. A muted orb stays still.
                    val t = phase?.value ?: 0f
                    val pulse = sin(t)
                    val level = if (stage == VoiceStage.Speaking) {
                        (mouth?.value ?: speechLevel()).let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                    } else 0f
                    val response = if (muted) 0f else tap.value
                    drawCircle(aura)
                    val energy = if (stage == VoiceStage.Listening) listeningLevel() else level
                    val wave = 1.18f + .025f * pulse + .065f * energy + .045f * response
                    drawCircle(accent.copy(alpha = .25f), radius * wave, style = rim)
                    drawCircle(accent.copy(alpha = .12f), radius * (wave + .065f), style = rim)
                    if (!muted && mode == MotionMode.Detailed) {
                        rotate(t * 180f / PI.toFloat()) {
                            repeat(24) { index ->
                                rotate(index * 15f) {
                                    val start = center + Offset(0f, -radius * 1.28f)
                                    drawLine(glint, start, start - Offset(0f, radius * (if (index % 3 == 0) .055f else .02f)),
                                        1.dp.toPx(), alpha = .65f)
                                }
                            }
                        }
                    }
                    if (!muted) {
                        val angle = if (thinking) t * 180f / PI.toFloat() else pulse * 10f
                        for (i in 0..2) {
                            drawArc(accent, angle + i * 120f - 30f, 22f + energy * 39f, false,
                                arcOrigin, arcSize, alpha = .84f, style = track)
                        }
                        rotate(if (thinking) t * 180f / PI.toFloat() else pulse * 9f) {
                            for (side in sides) {
                                val dot = center + Offset(.89f, .89f) * (side * radius)
                                val arm = radius * (.053f + .018f * side * pulse)
                                drawLine(Color.White, dot - Offset(0f, arm), dot + Offset(0f, arm), 2.dp.toPx(), StrokeCap.Round)
                                drawLine(Color.White, dot - Offset(arm, 0f), dot + Offset(arm, 0f), 2.dp.toPx(), StrokeCap.Round)
                                drawCircle(accent, arm * .54f, dot)
                            }
                        }
                    }
                    if (singing) {
                        for (side in sides) {
                            val note = center + Offset(
                                if (side < 0) -1.17f else 1.19f,
                                -.24f + side * .12f + .035f * pulse,
                            ) * radius
                            val stem = note + Offset(.047f, -.19f) * radius
                            drawCircle(accent, radius * .061f, note)
                            drawLine(accent, note + Offset(radius * .047f, 0f), stem, radius * .024f)
                            drawLine(accent, stem, stem + Offset(.052f, .05f) * radius, radius * .034f, StrokeCap.Round)
                        }
                    }
                    val image = portrait.value
                    if (image == null) {
                        if (decoded.value) fallback.value.draw(
                            this, stage, expression, clock?.value ?: 0f, tilt.value, level,
                        )
                    } else {
                        val r = radius * 1.13f
                        drawCircle(Color.White, r + 2.dp.toPx())
                        val pose = shanNiuPose(
                            stage, if (preview && singing) 1000f else clock?.value ?: 0f, level,
                            happy.value, caring.value, if (singing) .42f else shy.value,
                            singing = musical.value, curiosity = curiosity.value, tap = response,
                        )
                        clipPath(mask) {
                            animator.draw(this, image, r, if (muted) 0f else tilt.value * 0.35f, pose)
                        }
                        if (muted) drawCircle(accent.copy(alpha = .42f), r, style = rim)
                        else drawCircle(highlight, r, style = trim)
                    }
                }
            },
    )
}

@Preview(name = "傻妞 · 聆听、思考、唱歌", device = "spec:width=900dp,height=300dp,dpi=160", showBackground = true)
@Composable
private fun InteractionPreview() {
    Row {
        VoiceOrb(VoiceStage.Listening, {}, Modifier.size(300.dp))
        VoiceOrb(VoiceStage.Thinking, {}, Modifier.size(300.dp), XiaoYueExpression.Curious)
        VoiceOrb(VoiceStage.Speaking, {}, Modifier.size(300.dp), XiaoYueExpression.Singing) { .72f }
    }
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
