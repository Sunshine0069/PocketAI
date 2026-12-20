package com.example.pocketai.domain.chat

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Test

class PromptBuilderTest {
    @Test
    fun build_keepsMessagesInOriginalOrderWhenWithinLimits() {
        val messages = listOf(
            message("1", ChatRole.USER, "Hello"),
            message("2", ChatRole.ASSISTANT, "Hi"),
            message("3", ChatRole.USER, "How are you?"),
        )

        val result = PromptBuilder().build(messages)

        assertEquals(messages, result)
    }

    @Test
    fun build_keepsOnlyRecentMessagesWhenMessageLimitExceeded() {
        val messages = (1..5).map { index ->
            message(
                id = index.toString(),
                role = if (index % 2 == 0) ChatRole.ASSISTANT else ChatRole.USER,
                content = "message $index",
            )
        }

        val result = PromptBuilder(
            maxMessages = 3,
            maxCharacters = 1_000,
        ).build(messages)

        assertEquals(listOf("3", "4", "5"), result.map { it.id })
    }

    @Test
    fun build_truncatesNewestMessageWhenCharacterLimitExceeded() {
        val messages = listOf(
            message("1", ChatRole.USER, "a".repeat(10)),
            message("2", ChatRole.ASSISTANT, "b".repeat(10)),
            message("3", ChatRole.USER, "c".repeat(20)),
        )

        val result = PromptBuilder(
            maxMessages = 10,
            maxCharacters = 15,
        ).build(messages)

        assertEquals(1, result.size)
        assertEquals("3", result.single().id)
        assertEquals("c".repeat(15), result.single().content)
    }

    @Test
    fun build_keepsSystemMessagesBeforeRecentHistory() {
        val messages = listOf(
            message("system", ChatRole.SYSTEM, "You are helpful."),
            message("1", ChatRole.USER, "a".repeat(10)),
            message("2", ChatRole.ASSISTANT, "b".repeat(10)),
        )

        val result = PromptBuilder(
            maxMessages = 10,
            maxCharacters = 24,
        ).build(messages)

        assertEquals(listOf("system", "2"), result.map { it.id })
    }

    private fun message(
        id: String,
        role: ChatRole,
        content: String,
    ): ChatMessage {
        return ChatMessage(
            id = id,
            role = role,
            content = content,
            createdAtMillis = id.toLongOrNull() ?: 0L,
        )
    }
}
