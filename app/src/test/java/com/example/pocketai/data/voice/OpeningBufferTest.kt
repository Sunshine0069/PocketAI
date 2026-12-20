package com.example.pocketai.data.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningBufferTest {
    private val quiet = ShortArray(SpeechGate.FRAME)
    private fun frame(n: Int) = ShortArray(SpeechGate.FRAME) { n.toShort() }

    @Test
    fun retainsLast400msFollowedByNewAudioInPcm16Order() {
        val buffer = OpeningBuffer()
        for (i in 1..35) buffer.remember(frame(i))
        buffer.trigger()
        assertFalse(buffer.record(frame(-1234)))
        val samples = ByteBuffer.wrap(buffer.snapshot()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        assertEquals(21 * SpeechGate.FRAME, samples.remaining())
        for (i in 0..19) assertEquals(16 + i, samples.get(i * SpeechGate.FRAME).toInt())
        assertEquals(-1234, samples.get(20 * SpeechGate.FRAME).toInt())
        buffer.clear()
    }

    @Test
    fun noPaddingOrDuplicateFramesForAnEarlyInterruption() {
        val buffer = OpeningBuffer()
        buffer.remember(frame(7))
        buffer.trigger()
        buffer.record(frame(8))
        assertEquals(2 * SpeechGate.FRAME * 2, buffer.snapshot().size)
        buffer.clear()
    }

    @Test
    fun shortPauseDoesNotEndTheUtterance() {
        val buffer = OpeningBuffer()
        buffer.trigger()
        repeat(25) { assertFalse(buffer.record(quiet)) }
        assertFalse(buffer.record(frame(1300)))
        repeat(31) { assertFalse(buffer.record(quiet)) }
        assertTrue(buffer.record(quiet))
        assertFalse(buffer.full)
        buffer.clear()
    }

    @Test
    fun continuousNoiseIsBoundedAndFlaggedAsIncomplete() {
        val buffer = OpeningBuffer()
        val loud = frame(1600)
        repeat(20) { buffer.remember(loud) }
        buffer.trigger()
        repeat(999) { assertFalse(buffer.record(loud)) }
        assertTrue(buffer.record(loud))
        assertTrue(buffer.full)
        buffer.clear()
    }

    @Test
    fun rejectsClippedAndImpulsiveNoiseEvenAtPlausibleSpeechFrequencies() {
        val gate = SpeechGate(speaker = false)
        repeat(10) { gate.accepts(quiet) }
        val square = ShortArray(SpeechGate.FRAME) { if ((it / 40) % 2 == 0) 5000 else -5000 }
        val knocks = ShortArray(SpeechGate.FRAME) { if (it % 80 == 0) -30000 else 1 }
        repeat(30) {
            assertFalse(gate.accepts(square))
            assertFalse(gate.accepts(knocks))
        }
        val voice = ShortArray(SpeechGate.FRAME) { (5500 * sin(2 * PI * 200 * it / SpeechGate.RATE)).toInt().toShort() }
        repeat(7) { assertFalse(gate.accepts(voice)) }
        assertTrue(gate.accepts(voice))
    }
}
