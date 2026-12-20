package com.example.pocketai.domain.chat

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole

class PromptBuilder(
    private val maxMessages: Int = DEFAULT_MAX_MESSAGES,
    internal val maxCharacters: Int = DEFAULT_MAX_CHARACTERS,
) {
    init {
        require(maxMessages > 0) { "maxMessages must be positive." }
        require(maxCharacters > 0) { "maxCharacters must be positive." }
    }

    fun build(messages: List<ChatMessage>): List<ChatMessage> {
        if (messages.isEmpty()) {
            return emptyList()
        }

        val systemMessages = messages.filter { it.role == ChatRole.SYSTEM }
        val conversationMessages = messages.filter { it.role != ChatRole.SYSTEM }
        val selected = ArrayDeque<ChatMessage>()
        var usedCharacters = systemMessages.sumOf { it.content.length }

        for (message in conversationMessages.asReversed()) {
            if (selected.size >= maxMessages) {
                break
            }

            val remainingCharacters = maxCharacters - usedCharacters
            if (remainingCharacters <= 0) {
                if (selected.isEmpty()) {
                    selected.addFirst(message)
                }
                break
            }

            val content = when {
                message.content.length <= remainingCharacters -> message.content
                selected.isEmpty() -> message.content.take(remainingCharacters)
                else -> break
            }
            selected.addFirst(message.copy(content = content))
            usedCharacters += content.length
        }

        return systemMessages + selected
    }

    companion object {
        const val DEFAULT_MAX_MESSAGES = 20
        const val DEFAULT_MAX_CHARACTERS = 8_000
    }
}
