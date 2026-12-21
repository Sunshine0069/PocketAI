package com.example.pocketai.data.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceDisplayLevelTest {
    @Test fun clampsQuietAndLoudInput() {
        assertEquals(0f, displayLevel(-4f), 0f)
        assertEquals(.5f, displayLevel(6f), 0f)
        assertEquals(1f, displayLevel(23f), 0f)
    }

    @Test fun ignoresInvalidReadings() {
        assertEquals(0f, displayLevel(Float.NaN), 0f)
        assertEquals(0f, displayLevel(Float.POSITIVE_INFINITY), 0f)
    }
}
