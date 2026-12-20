package com.example.pocketai.data.voice

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** Rolling PCM16 energy only. The caller indexes it by played frames, not network arrival time. */
internal class SpeechEnvelope(bufferFrames: Int) {
    private val energy = LongArray(bufferFrames / WINDOW + 3)
    private var written = 0L

    @Synchronized
    fun append(bytes: ByteArray, offset: Int, count: Int) {
        for (i in offset until offset + count step 2) {
            val sample = (bytes[i].toInt() and 255) or (bytes[i + 1].toInt() shl 8)
            val slot = index(written)
            if (written % WINDOW == 0L) energy[slot] = 0
            energy[slot] += sample.toLong() * sample
            written++
        }
    }

    @Synchronized
    fun levelAt(head: Long): Float {
        if (head !in 0L until written || (written - 1) / WINDOW - head / WINDOW >= energy.size) return 0f
        val samples = minOf(WINDOW.toLong(), written - head / WINDOW * WINDOW)
        val rms = sqrt(energy[index(head)].toDouble() / samples)
        return ((rms - 110) / 4200).toFloat().coerceIn(0f, 1f)
    }

    private fun index(frame: Long) = (frame / WINDOW % energy.size).toInt()

    private companion object {
        const val WINDOW = 960 // 40 ms of 24 kHz mono
    }
}

/** Approximate Chinese syllables between optional system TTS range callbacks. */
internal fun syllableLevel(text: String, start: Int, elapsedMs: Long): Float {
    if (start !in text.indices || elapsedMs < 0) return 0f
    val index = start + (elapsedMs / 210L).toInt()
    val char = text.getOrNull(index) ?: return 0f
    if (!char.isLetterOrDigit()) return 0f
    val strength = 0.55f + (char.code % 5) * 0.085f
    return strength * sin(PI * (elapsedMs % 210L) / 210.0).toFloat()
}
