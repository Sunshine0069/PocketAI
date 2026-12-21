package com.example.pocketai.domain.chat

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole

internal object VoiceConversation {
    private const val IDENTITY = "你是傻妞"
    private const val STYLE = "$IDENTITY，正在语音聊天。用温柔自然的口语，先用短句回应重点。" +
        "分享喜事时轻快些，遇到烦恼时先体谅，再给建议。日常对话说两三句即可，用户要求详解时再展开。" +
        "少用称呼和语气词，不用表情符号、动作旁白或排版标记。"

    fun textPrompt(history: List<ChatMessage>): List<ChatMessage> =
        listOf(ChatMessage("assistant-name", ChatRole.SYSTEM, "$IDENTITY，是一个简洁、可靠的中文 AI 助手。")) + history

    fun prompt(history: List<ChatMessage>): List<ChatMessage> =
        listOf(ChatMessage("voice-style", ChatRole.SYSTEM, STYLE)) + history

    // Only apply to audio captured while the assistant's own speech was audible.
    fun shouldSend(text: String, assistant: String): Boolean {
        val words = text.filter(Char::isLetterOrDigit).lowercase()
        if (words.isBlank() || words in setOf("停", "停下", "暂停", "等一下", "等一等", "傻妞停一下", "停一下")) {
            return false
        }
        val spoken = assistant.filter(Char::isLetterOrDigit).lowercase()
        return words.length < 4 || words !in spoken
    }
}
