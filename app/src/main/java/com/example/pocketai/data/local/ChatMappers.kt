package com.example.pocketai.data.local

import com.example.pocketai.data.local.entity.ChatMessageEntity
import com.example.pocketai.data.local.entity.ConversationEntity
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.Conversation
import com.example.pocketai.model.ConversationSummary

internal fun ChatMessageEntity.toModel(): ChatMessage {
    return ChatMessage(
        id = id,
        role = ChatRole.entries.firstOrNull { it.name == role } ?: ChatRole.USER,
        content = content,
        createdAtMillis = createdAtMillis,
    )
}

internal fun ChatMessage.toEntity(conversationId: String): ChatMessageEntity {
    return ChatMessageEntity(
        id = id,
        conversationId = conversationId,
        role = role.name,
        content = content,
        createdAtMillis = createdAtMillis,
    )
}

internal fun ConversationEntity.toModel(messages: List<ChatMessage>): Conversation {
    return Conversation(
        id = id,
        title = title,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        messages = messages,
    )
}

internal fun ConversationEntity.toSummary(): ConversationSummary {
    return ConversationSummary(
        id = id,
        title = title,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
    )
}
