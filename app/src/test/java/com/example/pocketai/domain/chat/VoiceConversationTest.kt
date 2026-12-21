package com.example.pocketai.domain.chat

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceConversationTest {
    @Test
    fun styleIsRequestOnlyAndSurvivesLocalPromptBudgeting() {
        val messages = listOf(ChatMessage("u", ChatRole.USER, "聊聊今天的计划"))
        val prompt = PromptBuilder(10, 800).build(VoiceConversation.prompt(messages))
        assertEquals(ChatRole.SYSTEM, prompt.first().role)
        assertTrue(prompt.first().content.contains("傻妞"))
        assertEquals(messages, prompt.drop(1))
        val typed = VoiceConversation.textPrompt(messages)
        assertTrue(typed.first().content.contains("傻妞"))
        assertFalse(typed.first().content.contains("语音聊天"))
        assertEquals(messages, typed.drop(1))
        assertEquals(1, messages.size)
        assertEquals(messages, PromptBuilder().build(messages))
    }

    @Test
    fun ignoresStopCommandsAndQuotedSpeakerOutputButKeepsANewQuestion() {
        val reply = "可以先去公园，沿着湖边走一走。"
        assertFalse(VoiceConversation.shouldSend("等一下！", reply))
        assertFalse(VoiceConversation.shouldSend("傻妞停一下", reply))
        assertFalse(VoiceConversation.shouldSend("公园沿着湖边走一走", reply))
        assertFalse(VoiceConversation.shouldSend("……", reply))
        assertTrue(VoiceConversation.shouldSend("等一下，公园几点关门？", reply))
        assertTrue(VoiceConversation.shouldSend("为什么？", reply))
    }
}
