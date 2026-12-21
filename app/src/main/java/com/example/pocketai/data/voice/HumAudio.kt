package com.example.pocketai.data.voice

import com.example.pocketai.domain.chat.HumSong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.math.cos
import kotlin.math.PI

/** Mono, 24 kHz, signed little-endian PCM16, matching PcmPlayer. */
internal fun humAudio(song: HumSong, read: (String) -> ByteArray): Flow<ByteArray> = flow {
    val notes = song.notes
    if (notes == null) {
        emit(read(song.style.asset))
        return@flow
    }
    val bank = mutableMapOf<Int, ByteArray>()
    val unit = song.style.beatMillis * 24
    for ((i, pitch) in notes.withIndex()) {
        if (pitch < 0) {
            emit(ByteArray(unit * 2))
            continue
        }
        val beats = when {
            i == notes.lastIndex -> 3
            i % 3 == 0 || i == 7 -> 2
            else -> 1
        }
        val frames = unit * beats
        val sample = bank.getOrPut(pitch) { read("tone$pitch") }.copyOf(frames * 2)
        // Smooth the cut at the new note boundary to avoid clicks.
        val fade = 1800
        for (j in 0 until fade) {
            val index = 2 * (frames - fade + j)
            val value = (sample[index].toInt() and 255) or (sample[index + 1].toInt() shl 8)
            val faded = (value * (1 + cos(PI * j / fade)) * .5).toInt()
            sample[index] = faded.toByte()
            sample[index + 1] = (faded shr 8).toByte()
        }
        emit(sample)
    }
}
