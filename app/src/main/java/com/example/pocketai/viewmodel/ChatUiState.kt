package com.example.pocketai.viewmodel

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ConversationSummary
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutputError

enum class CloudAction { SEND, REPEAT }

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val selectedEngine: AiEngineType = AiEngineType.REMOTE,
    val isSelectedEngineAvailable: Boolean = true,
    val isGenerating: Boolean = false,
    val hasPlayback: Boolean = false,
    val pendingReply: ChatMessage? = null,
    val isLoadingHistory: Boolean = false,
    val isListening: Boolean = false,
    val autoSpeak: Boolean = false,
    val conversations: List<ConversationSummary> = emptyList(),
    val currentConversationId: String? = null,
    val cloudSessionId: String? = null,
    val pendingCloudAction: CloudAction? = null,
    val showConversationList: Boolean = false,
    val isLoadingConversations: Boolean = false,
    val deletingConversationId: String? = null,
    val conversationError: Boolean = false,
    val error: AiError? = null,
    val voiceError: VoiceInputError? = null,
    val speechError: VoiceOutputError? = null,
) {
    // Old records have no engine metadata. A restored session starts without consent.
    val needsCloudConsent: Boolean
        get() = selectedEngine == AiEngineType.REMOTE && messages.isNotEmpty() &&
            (currentConversationId == null || currentConversationId != cloudSessionId)

    val canSend: Boolean
        get() = input.isNotBlank() &&
            isSelectedEngineAvailable &&
            !isGenerating &&
            !isLoadingHistory &&
            !isListening &&
            !showConversationList
}
