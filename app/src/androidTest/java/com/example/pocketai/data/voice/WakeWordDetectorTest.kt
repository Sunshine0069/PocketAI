package com.example.pocketai.data.voice

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Synthesized Mandarin fixtures, 16 kHz PCM16 mono. No microphone or network access. */
@RunWith(AndroidJUnit4::class)
class WakeWordDetectorTest {
    @Test
    fun packagedModelAcceptsShanNiuAndRejectsXiaoNiu() {
        assertFalse(matches("xiaoniu.pcm"))
        assertTrue(matches("shanniu.pcm"))
    }

    @Test
    fun detectionDoesNotDependOnWhenTheSpeakerStarts() {
        for (leadingFrames in listOf(0, 3, 8, 14)) {
            assertTrue("missed after $leadingFrames frames", matches("shanniu.pcm", leadingFrames))
            assertFalse("false trigger after $leadingFrames frames", matches("xiaoniu.pcm", leadingFrames))
        }
    }

    private fun matches(file: String, leadingFrames: Int = 10): Boolean {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bytes = instrumentation.context.assets.open("wake/$file").use { it.readBytes() }
        val pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        WakeWordDetector(instrumentation.targetContext.assets).use { detector ->
            val frame = FloatArray(320)
            repeat(leadingFrames) { if (detector.accept(frame)) return true }
            while (pcm.hasRemaining()) {
                for (i in frame.indices) frame[i] = if (pcm.hasRemaining()) pcm.get() / 32768f else 0f
                if (detector.accept(frame)) return true
            }
            frame.fill(0f)
            repeat(50) { if (detector.accept(frame)) return true }
            return false
        }
    }
}
