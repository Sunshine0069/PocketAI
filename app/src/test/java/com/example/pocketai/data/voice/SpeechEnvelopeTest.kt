package com.example.pocketai.data.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechEnvelopeTest {
    private fun samples(value: Int, count: Int = 960): ByteArray {
        val data = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(count) { data.putShort(value.toShort()) }
        return data.array()
    }

    @Test
    fun followsPlaybackHeadEvenWhenTheNextWindowHasAlreadyArrived() {
        val envelope = SpeechEnvelope(4000)
        val bytes = samples(0) + samples(-2210) + samples(0)
        envelope.append(bytes, 0, bytes.size)
        assertEquals(0f, envelope.levelAt(959), 0f)
        assertEquals(0.5f, envelope.levelAt(960), 0.001f)
        assertEquals(0f, envelope.levelAt(1920), 0f)
    }

    @Test
    fun shortWritesAndPartialWindowsUseOnlyAcceptedFrames() {
        val bytes = samples(2210, 1000)
        val envelope = SpeechEnvelope(3000)
        envelope.append(bytes, 0, 600)
        envelope.append(bytes, 600, 1400)
        assertEquals(0.5f, envelope.levelAt(0), 0.001f)
        assertEquals(0.5f, envelope.levelAt(999), 0.001f)
        assertEquals(0f, envelope.levelAt(1000), 0f)
    }

    @Test
    fun handlesExtremeSamplesSilenceAndRingReuse() {
        val envelope = SpeechEnvelope(960)
        val loud = samples(-32768)
        val quiet = samples(40)
        repeat(4) { envelope.append(loud, 0, loud.size) }
        assertEquals(1f, envelope.levelAt(0), 0f)
        envelope.append(quiet, 0, quiet.size)
        envelope.append(loud, 0, loud.size)
        assertEquals(0f, envelope.levelAt(960), 0f)
        assertEquals(0f, envelope.levelAt(4 * 960L), 0f)
        assertEquals(1f, envelope.levelAt(5 * 960L), 0f)
        assertEquals(0f, envelope.levelAt(6 * 960L), 0f)
    }

    @Test
    fun systemTimingRespectsPunctuationRangeRestartsAndEnd() {
        val phrase = "嗨，你好！"
        assertTrue(syllableLevel(phrase, 0, 100) > 0.4f)
        assertEquals(0f, syllableLevel(phrase, 0, 310), 0f)
        assertTrue(syllableLevel(phrase, 2, 100) > 0.4f)
        assertEquals(0f, syllableLevel(phrase, 2, 900), 0f)
        assertEquals(0f, syllableLevel(phrase, -1, 10), 0f)
    }
}
