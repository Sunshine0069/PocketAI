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
    val browOffset: Float = 0f,
    val roundness: Float = 0f,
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
    singing: Float = 0f,
    curiosity: Float = 0f,
    tap: Float = 0f,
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
    // All oscillations complete an integral number of periods on the shared clock.
    val song = if (stage == VoiceStage.Speaking) singing.coerceIn(0f, 1f) else 0f
    val sway = sin(5f * cycle)
    val hold = ((sin(3f * cycle) - .32f) * 2.3f).coerceIn(0f, 1f)
    val closed = hold * hold * (3f - 2f * hold) * song
    val pondering = if (thinking) .5f + .5f * sin(4f * cycle) else 0f
    val raised = maxOf(curiosity, pondering * .65f)
    val tapResponse = tap.coerceIn(0f, 1f)
    val eyelids = eyeOpenness(timeMs) * (1f - closed) * (1f - .86f * tapResponse)
    return ShanNiuPose(
        lift = (-6f * breath + 4f * nod + 5f * shy - 3f * pondering +
            3.2f * song * sin(10f * cycle) + 8f * tapResponse).coerceIn(-14f, 14f),
        roll = .55f * sin(2f * cycle) + 1.1f * nod + 2.8f * song * sway - raised,
        lids = eyelids * (1f - 0.22f * shy - 0.12f * happy),
        jaw = jaw,
        smile = ((if (thinking) -.35f else happy - caring + .32f * shy) +
            .6f * tapResponse - .22f * curiosity).coerceIn(-1f, 1f),
        blush = (.60f * shy + .23f * happy + .24f * tapResponse).coerceAtMost(1f),
        brow = if (thinking) .44f else maxOf(caring, .45f * curiosity),
        browOffset = .43f * raised,
        roundness = jaw * (.22f + song * (.42f + .20f * sin(13f * cycle))),
    )
}
