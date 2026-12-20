package com.example.pocketai.domain.chat

import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplyPlanTest {
    private val question = ChatMessage("q", ChatRole.USER, "解释协程")
    private val answer = ChatMessage("a", ChatRole.ASSISTANT, "原回答")

    @Test
    fun retryReusesQuestionWithoutDuplicatingIt() {
        val plan = checkNotNull(ReplyPlan.repeatLast(listOf(question)))
        assertEquals(listOf(question), plan.prompt)
        assertEquals("new", plan.answer("new", "回复", stopped = false)?.id)
    }

    @Test
    fun regenerationExcludesOnlyLastAnswerAndReplacesItsId() {
        val earlier = listOf(question.copy(id = "1"), answer.copy(id = "2"))
        val plan = checkNotNull(ReplyPlan.repeatLast(earlier + question + answer))
        assertEquals(earlier + question, plan.prompt)
        val next = checkNotNull(plan.answer("draft", "新回答", stopped = false))
        assertEquals(answer.id, next.id)
        assertEquals("新回答", next.content)
    }

    @Test
    fun stoppedRegenerationDoesNotOverwritePreviousAnswer() {
        val plan = checkNotNull(ReplyPlan.repeatLast(listOf(question, answer)))
        assertNull(plan.answer("draft", "未完成", stopped = true))
        assertEquals(answer, plan.previous)
    }

    @Test
    fun stoppedFirstAnswerStillSavesPartialText() {
        val plan = ReplyPlan.send(emptyList(), question)
        assertEquals("开头", plan.answer("new", "开头", stopped = true)?.content)
    }

    @Test
    fun noRetryWithoutAQuestion() {
        assertNull(ReplyPlan.repeatLast(emptyList()))
        assertNull(ReplyPlan.repeatLast(listOf(answer)))
    }
}
