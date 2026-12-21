package com.example.pocketai.ui.voice

import com.example.pocketai.viewmodel.VoiceStage
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Distances are in the original portrait's 1344-unit, top-aligned square. */
internal data class ShanNiuPose(
    val lift: Float,
    val roll: Float,
    val lids: Float,
    val jaw: Float,
    val smile: Float,
    val blush: Float,
    val brow: Float,
)

/** Independent of refresh rate, with a slightly slower release between syllables. */
internal fun nextMouthLevel(current: Float, input: Float, elapsedNanos: Long): Float {
    val target = if (input.isFinite()) input.coerceIn(0f, 1f) else 0f
    val duration = if (target > current) 26_000_000f else 50_000_000f
    val mix = 1f - exp(-elapsedNanos.coerceAtLeast(0L) / duration)
    return current + (target - current) * mix
}

internal fun shanNiuPose(
    stage: VoiceStage,
    timeMs: Float,
    level: Float,
    happy: Float,
    caring: Float,
    shy: Float,
): ShanNiuPose {
    if (stage == VoiceStage.Muted) return ShanNiuPose(0f, 0f, 0f, 0f, 0f, 0f, 0f)
    val cycle = timeMs * (2 * PI / FACE_CYCLE_MS).toFloat()
    val breath = sin(3f * cycle)
    val nod = if (stage == VoiceStage.Listening) sin(6f * cycle).coerceAtLeast(0f) else 0f
    val thinking = stage == VoiceStage.Thinking
    val jaw = if (stage == VoiceStage.Speaking && level.isFinite()) {
        // Suppress the noise floor and keep quieter syllables visible.
        sqrt(((level - 0.045f) / 0.955f).coerceIn(0f, 1f))
    } else 0f
    return ShanNiuPose(
        lift = -6f * breath + 4f * nod + 5f * shy,
        roll = 0.55f * sin(2f * cycle) + 0.6f * nod,
        lids = eyeOpenness(timeMs) * (1f - 0.22f * shy - 0.12f * happy),
        jaw = jaw,
        smile = if (thinking) -0.45f else happy - caring + 0.32f * shy,
        blush = 0.60f * shy + 0.23f * happy,
        brow = if (thinking) 0.65f else caring,
    )
}
