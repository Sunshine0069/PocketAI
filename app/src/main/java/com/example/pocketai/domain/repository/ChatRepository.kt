package com.example.pocketai.domain.repository

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.Conversation
import com.example.pocketai.model.ConversationSummary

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

    suspend fun generateReply(messages: List<ChatMessage>): String
}
