package com.example.pocketai.domain.chat

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.MemoryField
import com.example.pocketai.model.PersonalMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryContextTest {
    private val question = ChatMessage("q", ChatRole.USER, "接着聊上次的话题")
    private val history = listOf(question)
    private val profile = PersonalMemory(enabled = true, entries = mapOf(
        MemoryField.NAME to "林嘉", MemoryField.NICKNAME to "小林",
        MemoryField.INTERESTS to "摄影", MemoryField.PREFERENCES to "短句", MemoryField.TOPIC to "骑行路线",
    ))

    @Test
    fun disabledAndUnapprovedCloudLeaveThePromptUntouched() {
        assertSame(history, MemoryContext.attach(history, profile, AiEngineType.REMOTE, 8000))
        val off = profile.copy(enabled = false, allowCloud = true)
        for (engine in AiEngineType.entries) {
            assertSame(history, MemoryContext.attach(history, off, engine, 800))
        }
        assertSame(history, MemoryContext.attach(history, PersonalMemory(enabled = true), AiEngineType.LOCAL, 800))
    }

    @Test
    fun localVoicePreservesStyleAndLatestQuestionWithoutChangingHistory() {
        val voice = VoiceConversation.prompt(history)
        val prompt = MemoryContext.attach(voice, profile, AiEngineType.LOCAL, 800)
        val system = prompt.single { it.role == ChatRole.SYSTEM }.content
        assertTrue(system.startsWith(voice.first().content))
        profile.entries.values.forEach { assertTrue(system.contains(it)) }
        assertEquals(question, prompt.last())
        assertFalse(voice.first().content.contains("小林"))
        assertEquals(listOf(question), history)
    }

    @Test
    fun memoryCannotDisplaceALongQuestion() {
        val long = listOf(question.copy(content = "问".repeat(780)))
        val prompt = MemoryContext.attach(long, profile, AiEngineType.LOCAL, 800)
        assertEquals(long, PromptBuilder(maxCharacters = 800).build(prompt))
    }

    @Test
    fun topicUsesOnlyTheLastTurnAndDoesNotSplitEmoji() {
        val answer = ChatMessage("a", ChatRole.ASSISTANT, "先选一条路线")
        val draft = MemoryContext.topicDraft(listOf(question.copy(content = "旧问题"), question, answer))
        assertEquals("问：接着聊上次的话题 答：先选一条路线", draft)
        assertNull(MemoryContext.topicDraft(listOf(answer)))
        val long = question.copy(content = "路".repeat(119) + "🚴")
        assertEquals("路".repeat(119), MemoryContext.topicDraft(listOf(long)))
    }
}
