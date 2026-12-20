package com.example.pocketai.model

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM,
}
