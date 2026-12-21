package com.example.pocketai.data.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordSessionTest {
    @Test
    fun joinsShortReadsNormalizesAndStopsAtFirstDetection() = runBlocking {
        var reads = 0
        var frames = 0
        var last: FloatArray? = null
        val result = detectWakeWord(
            read = { pcm, offset, size ->
                val count = minOf(97, size)
                pcm.fill(if (offset == 0) Short.MIN_VALUE else Short.MAX_VALUE, offset, offset + count)
                reads++
                count
            },
            accept = { frame ->
                assertEquals(320, frame.size)
                assertEquals(-1f, frame.first(), 0f)
                assertEquals(32767f / 32768f, frame.last(), 0f)
                last = frame
                ++frames == 2
            },
        )
        assertEquals(WakeResult.DETECTED, result)
        assertEquals(8, reads)
        assertTrue(checkNotNull(last).all { it == 0f })
    }

    @Test
    fun recorderErrorDoesNotSubmitPartialFrame() = runBlocking {
        val result = detectWakeWord(
            read = { _, offset, _ -> if (offset == 0) 40 else -3 },
            accept = { error("incomplete input") },
        )
        assertEquals(WakeResult.AUDIO_ERROR, result)
    }

    @Test
    fun silentInputTimesOutWithoutDetection() = runBlocking {
        val result = detectWakeWord(
            read = { _, _, _ -> 0 },
            accept = { error("no audio") },
            timeoutMillis = 30L,
        )
        assertEquals(WakeResult.TIMEOUT, result)
    }

    @Test
    fun cancellationClearsAudioWithoutPublishingAResult() = runBlocking {
        val started = CompletableDeferred<ShortArray>()
        val job = launch {
            detectWakeWord(
                read = { pcm, _, _ ->
                    pcm.fill(99)
                    started.complete(pcm)
                    0
                },
                accept = { false },
            )
            error("cancelled test must not publish a detection")
        }
        val buffer = started.await()
        job.cancelAndJoin()
        assertTrue(buffer.all { it == 0.toShort() })
    }
}
