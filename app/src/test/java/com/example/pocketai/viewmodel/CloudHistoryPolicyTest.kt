package com.example.pocketai.viewmodel

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudHistoryPolicyTest {
    private val history = ChatUiState(
        currentConversationId = "a",
        messages = listOf(ChatMessage("q", ChatRole.USER, "本地问题")),
    )

    @Test
    fun unknownHistoryRequiresConsentEvenForUnansweredQuestion() {
        assertTrue(history.needsCloudConsent)
        assertTrue(history.copy(currentConversationId = null).needsCloudConsent)
    }

    @Test
    fun permissionOnlyAppliesToSameSession() {
        val allowed = history.copy(cloudSessionId = "a")
        assertFalse(allowed.needsCloudConsent)
        assertTrue(allowed.copy(currentConversationId = "b").needsCloudConsent)
    }

    @Test
    fun localAndEmptyConversationsNeedNoHistoryPrompt() {
        assertFalse(history.copy(selectedEngine = AiEngineType.LOCAL).needsCloudConsent)
        assertFalse(ChatUiState().needsCloudConsent)
    }
}
