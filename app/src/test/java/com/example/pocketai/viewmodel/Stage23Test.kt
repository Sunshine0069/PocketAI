package com.example.pocketai.viewmodel

import com.example.pocketai.data.repository.ChatRepositoryImpl
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.LocalModelSpec
import org.junit.Assert.*
import org.junit.Test

class Stage23Test {
    @Test fun chatToggleDoesNotMuteVoiceCalls() {
        val silent = ChatUiState(autoSpeak = false)
        assertFalse(silent.shouldSpeak(voiceTurn = false, chatVisible = true))
        assertTrue(silent.shouldSpeak(voiceTurn = true, chatVisible = false))
        val audible = silent.copy(autoSpeak = true)
        assertTrue(audible.shouldSpeak(voiceTurn = false, chatVisible = true))
        assertFalse(audible.shouldSpeak(voiceTurn = false, chatVisible = false))
        assertTrue(audible.shouldSpeak(voiceTurn = true, chatVisible = false))
    }

    @Test fun recommendationIsConservativeForSmallDevices() {
        val gb = 1024L * 1024 * 1024
        assertEquals(LocalModelSpec.DEFAULT, LocalModelSpec.recommended(8 * gb, false))
        assertEquals(LocalModelSpec.DEFAULT, LocalModelSpec.recommended(12 * gb, true))
        assertEquals(LocalModelSpec.QWEN25_1_5B, LocalModelSpec.recommended(12 * gb, false))
        assertEquals(2, LocalModelSpec.choices.map { it.fileName }.distinct().size)
    }

    @Test fun fallbackOnlyBeforeFirstCloudChunkAndOnConnectionFailure() {
        assertTrue(ChatRepositoryImpl.canRetryLocally(AiEngineType.REMOTE, false, AiErrorKind.NETWORK))
        assertTrue(ChatRepositoryImpl.canRetryLocally(AiEngineType.REMOTE, false, AiErrorKind.TIMEOUT))
        assertFalse(ChatRepositoryImpl.canRetryLocally(AiEngineType.REMOTE, true, AiErrorKind.TIMEOUT))
        assertFalse(ChatRepositoryImpl.canRetryLocally(AiEngineType.REMOTE, false, AiErrorKind.AUTHENTICATION))
        assertFalse(ChatRepositoryImpl.canRetryLocally(AiEngineType.LOCAL, false, AiErrorKind.NETWORK))
    }
}
