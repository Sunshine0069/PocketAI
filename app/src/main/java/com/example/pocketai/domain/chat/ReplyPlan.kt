package com.example.pocketai.domain.chat

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole

/** Keep the old answer visible and persisted until its replacement succeeds. */
internal class ReplyPlan private constructor(
    val prompt: List<ChatMessage>,
    val previous: ChatMessage?,
) {
    val question: ChatMessage get() = prompt.last()

    fun answer(id: String, content: String, stopped: Boolean): ChatMessage? {
        if (stopped && previous != null) return null
        return ChatMessage(
            id = previous?.id ?: id,
            role = ChatRole.ASSISTANT,
            content = content,
            createdAtMillis = maxOf(System.currentTimeMillis(), question.createdAtMillis + 1),
        )
    }

    companion object {
        fun send(history: List<ChatMessage>, question: ChatMessage) =
            ReplyPlan(history + question, null)

        fun repeatLast(history: List<ChatMessage>): ReplyPlan? {
            val previous = history.lastOrNull()?.takeIf { it.role == ChatRole.ASSISTANT }
            val prompt = if (previous == null) history else history.dropLast(1)
            if (prompt.lastOrNull()?.role != ChatRole.USER) return null
            return ReplyPlan(prompt, previous)
        }
    }
}
