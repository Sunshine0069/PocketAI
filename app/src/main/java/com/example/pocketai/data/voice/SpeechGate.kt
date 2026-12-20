package com.example.pocketai.data.voice

import kotlin.math.sqrt

/** A frame is 20 ms of 16 kHz mono PCM. Reject the route's startup transient and short clicks. */
internal class SpeechGate(private val speaker: Boolean) {
    private var frames = 0
    private var noise = 0.0
    private var sustained = 0

    fun accepts(samples: ShortArray): Boolean {
        require(samples.size == FRAME)
        var energy = 0.0
        var crossings = 0
        var previous = samples[0]
        for (sample in samples) {
            energy += sample.toDouble() * sample
            if ((previous < 0) != (sample < 0)) crossings++
            previous = sample
        }
        val rms = sqrt(energy / FRAME)
        val minimum = if (speaker) 1150.0 else 580.0
        val peak = samples.maxOf { kotlin.math.abs(it.toInt()) }.toDouble()
        if (++frames <= 10) {
            noise += (minOf(rms, minimum) - noise) / frames
            return false
        }
        val threshold = maxOf(minimum, noise * if (speaker) 3.2 else 2.5)
        // Exclude clipped square waves and isolated high-energy knocks.
        val crest = peak / rms.coerceAtLeast(1.0)
        if (rms >= threshold && crossings in 3..115 && crest in 1.10..6.5) {
            sustained++
        } else {
            sustained = (sustained - 2).coerceAtLeast(0)
            noise = noise * 0.95 + minOf(rms, minimum) * 0.05
        }
        return sustained >= if (speaker) 11 else 8
    }

    companion object {
        const val RATE = 16_000
        const val FRAME = RATE / 50
    }
}
