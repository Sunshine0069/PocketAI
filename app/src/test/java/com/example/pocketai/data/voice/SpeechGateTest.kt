package com.example.pocketai.data.voice

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechGateTest {
    private val quiet = ShortArray(SpeechGate.FRAME)
    private fun tone(amplitude: Int) = ShortArray(SpeechGate.FRAME) {
        (amplitude * sin(2.0 * PI * 200 * it / SpeechGate.RATE)).toInt().toShort()
    }

    @Test
    fun ignoresStartupNoiseAndShortTransients() {
        val gate = SpeechGate(speaker = false)
        val strong = tone(5000)
        repeat(10) { assertFalse(gate.accepts(strong)) }
        repeat(25) { assertFalse(gate.accepts(quiet)) }
        repeat(5) { assertFalse(gate.accepts(strong)) }
        repeat(12) { assertFalse(gate.accepts(quiet)) }
        repeat(5) { assertFalse(gate.accepts(strong)) }
    }

    @Test
    fun rejectsSteadyOffsetHissAndQuietFrames() {
        val gate = SpeechGate(speaker = false)
        val hiss = ShortArray(SpeechGate.FRAME) { if (it % 2 == 0) 5000 else -5000 }
        val offset = ShortArray(SpeechGate.FRAME) { 3000 }
        repeat(20) { assertFalse(gate.accepts(quiet)) }
        repeat(30) { assertFalse(gate.accepts(hiss)) }
        repeat(30) { assertFalse(gate.accepts(offset)) }
        repeat(30) { assertFalse(gate.accepts(tone(300))) }
    }

    @Test
    fun sustainedVoicedFramesCanInterruptAfterCalibration() {
        val gate = SpeechGate(speaker = false)
        repeat(10) { assertFalse(gate.accepts(quiet)) }
        repeat(7) { assertFalse(gate.accepts(tone(2200))) }
        assertTrue(gate.accepts(tone(2200)))
    }

    @Test
    fun speakerUsesHigherThresholdAndLongerConfirmation() {
        val gate = SpeechGate(speaker = true)
        repeat(10) { assertFalse(gate.accepts(quiet)) }
        repeat(20) { assertFalse(gate.accepts(tone(1100))) }
        repeat(10) { assertFalse(gate.accepts(tone(5500))) }
        assertTrue(gate.accepts(tone(5500)))
    }
}
