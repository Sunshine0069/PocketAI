package com.example.pocketai.domain.repository

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.Conversation
import com.example.pocketai.model.ConversationSummary
import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    suspend fun getConversations(): List<ConversationSummary>

    suspend fun getLatestConversation(): Conversation?

    suspend fun getConversation(conversationId: String): Conversation?

    suspend fun createConversation(conversationId: String)

    suspend fun deleteConversation(conversationId: String)

    suspend fun saveMessage(
        conversationId: String,
        message: ChatMessage,
    )

    fun streamReply(messages: List<ChatMessage>, requestedEngine: AiEngineType): Flow<String>

    suspend fun generateReply(messages: List<ChatMessage>): String
}
