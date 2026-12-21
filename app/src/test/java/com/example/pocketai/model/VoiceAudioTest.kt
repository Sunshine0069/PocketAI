package com.example.pocketai.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAudioTest {
    private val phone = setOf(VoiceOutput.SPEAKER, VoiceOutput.EARPIECE)

    @Test
    fun autoPrefersConnectedHeadsets() {
        assertEquals(VoiceOutput.SPEAKER, VoiceOutput.AUTO.resolve(phone))
        val bluetooth = phone + VoiceOutput.BLUETOOTH
        assertEquals(VoiceOutput.BLUETOOTH, VoiceOutput.AUTO.resolve(bluetooth))
        assertEquals(VoiceOutput.WIRED, VoiceOutput.AUTO.resolve(bluetooth + VoiceOutput.WIRED))
        assertNull(VoiceOutput.AUTO.resolve(emptySet()))
    }

    @Test
    fun respectsManualChoiceAndDoesNotSubstituteSpeakerForMissingHeadset() {
        assertEquals(VoiceOutput.EARPIECE, VoiceOutput.EARPIECE.resolve(phone + VoiceOutput.BLUETOOTH))
        assertNull(VoiceOutput.BLUETOOTH.resolve(phone))
        assertTrue(VoiceOutput.BLUETOOTH.headset)
        assertTrue(VoiceOutput.WIRED.headset)
        assertFalse(VoiceOutput.SPEAKER.headset)
    }

    @Test
    fun interruptionKeepsOpeningByDefaultAndCanBeDisabled() {
        val enabled = VoiceAudio(outputs = phone, current = VoiceOutput.EARPIECE)
        assertTrue(enabled.interruptEnabled)
        assertTrue(enabled.keepOpening)
        val disabled = enabled.copy(interruptEnabled = false, keepOpening = false)
        assertNull(disabled.monitorOutput(speaking = true))
        assertNull(enabled.monitorOutput(speaking = false))
        assertNull(enabled.copy(switching = true).monitorOutput(speaking = true))
        assertNull(enabled.copy(current = null).monitorOutput(speaking = true))
        assertEquals(VoiceOutput.EARPIECE, enabled.monitorOutput(speaking = true))
    }
}
