package com.example.pocketai.data.voice

/** 400 ms before detection, then at most 20 seconds including the trailing silence. */
internal class OpeningBuffer {
    private val history = Array(HISTORY) { ShortArray(SpeechGate.FRAME) }
    private var count = 0
    private var cursor = 0
    private var silence = 0
    private var length = 0
    private var pcm: ByteArray? = null
    var full = false
        private set

    fun remember(frame: ShortArray) {
        frame.copyInto(history[cursor])
        cursor = (cursor + 1) % HISTORY
        count = minOf(count + 1, HISTORY)
    }

    fun trigger() {
        pcm = ByteArray((HISTORY + MAX_FRAMES) * SpeechGate.FRAME * 2)
        repeat(count) { append(history[(cursor - count + HISTORY + it) % HISTORY]) }
    }

    fun record(frame: ShortArray): Boolean {
        append(frame)
        val energy = frame.sumOf { it.toLong() * it }
        silence = if (energy < frame.size * 360L * 360L) silence + 1 else 0
        full = length >= (count + MAX_FRAMES) * SpeechGate.FRAME * 2
        return silence >= 32 || full
    }

    private fun append(frame: ShortArray) {
        val bytes = checkNotNull(pcm)
        for (sample in frame) {
            bytes[length++] = sample.toByte()
            bytes[length++] = (sample.toInt() shr 8).toByte()
        }
    }

    fun snapshot(): ByteArray = checkNotNull(pcm).copyOf(length)

    fun clear() {
        history.forEach { it.fill(0) }
        pcm?.fill(0)
        pcm = null
    }

    private companion object {
        const val HISTORY = 20
        const val MAX_FRAMES = 1000
    }
}
