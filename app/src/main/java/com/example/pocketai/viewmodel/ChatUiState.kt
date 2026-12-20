package com.example.pocketai.viewmodel

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ConversationSummary
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutputError

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val selectedEngine: AiEngineType = AiEngineType.REMOTE,
    val isSelectedEngineAvailable: Boolean = true,
    val isGenerating: Boolean = false,
    val isLoadingHistory: Boolean = false,
    val isListening: Boolean = false,
    val conversations: List<ConversationSummary> = emptyList(),
    val currentConversationId: String? = null,
    val showConversationList: Boolean = false,
    val isLoadingConversations: Boolean = false,
    val deletingConversationId: String? = null,
    val conversationError: Boolean = false,
    val error: AiError? = null,
    val voiceError: VoiceInputError? = null,
    val speechError: VoiceOutputError? = null,
) {
    val canSend: Boolean
        get() = input.isNotBlank() &&
            isSelectedEngineAvailable &&
            !isGenerating &&
            !isLoadingHistory &&
            !isListening &&
            !showConversationList
}
