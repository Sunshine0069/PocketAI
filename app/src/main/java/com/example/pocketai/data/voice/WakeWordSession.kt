package com.example.pocketai.data.voice

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WakeResult { DETECTED, TIMEOUT, PERMISSION, AUDIO_ERROR, MODEL_ERROR }

/** Non-blocking PCM16 reader. Only a complete 20 ms frame is passed to the model. */
internal suspend fun detectWakeWord(
    read: (ShortArray, Int, Int) -> Int,
    accept: (FloatArray) -> Boolean,
    timeoutMillis: Long = 15_000L,
): WakeResult = withTimeoutOrNull(timeoutMillis) {
    val pcm = ShortArray(320)
    val samples = FloatArray(pcm.size)
    var offset = 0
    var emptyReads = 0
    try {
        var detected = false
        while (!detected) {
            currentCoroutineContext().ensureActive()
            val count = read(pcm, offset, pcm.size - offset)
            if (count !in 0..pcm.size - offset) return@withTimeoutOrNull WakeResult.AUDIO_ERROR
            if (count == 0) {
                if (++emptyReads >= 250) return@withTimeoutOrNull WakeResult.AUDIO_ERROR
                delay(8)
                continue
            }
            emptyReads = 0
            offset += count
            if (offset == pcm.size) {
                for (i in pcm.indices) samples[i] = pcm[i] / 32768f
                detected = accept(samples)
                offset = 0
            }
        }
        currentCoroutineContext().ensureActive()
        WakeResult.DETECTED
    } finally {
        pcm.fill(0)
        samples.fill(0f)
    }
} ?: WakeResult.TIMEOUT
