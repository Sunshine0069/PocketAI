package com.example.pocketai.data.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenTextTest {
    @Test
    fun cleansDecorationAndSkipsCodeAndLinkTargets() {
        val text = "## **你好** [小悦](https://example.org)\n```kt\nval x = 42\n```"
        assertEquals(listOf("你好 小悦\n代码请查看屏幕。"), SpokenText.phrases(text))
    }

    @Test
    fun respectsSentenceBoundariesAndPreservesAllWords() {
        val first = "早上好".repeat(40) + "。"
        val text = first + "一起去散步吧".repeat(120)
        val phrases = SpokenText.phrases(text)
        assertEquals(first, phrases.first())
        assertEquals(text, phrases.joinToString(""))
        assertTrue(phrases.all { it.length in 1..240 })
    }

    @Test
    fun keepsSurrogatePairsTogether() {
        val text = "听".repeat(239) + "🌷今天"
        val parts = SpokenText.phrases(text)
        assertFalse(parts.first().last().isHighSurrogate())
        assertEquals(text, parts.joinToString(""))
    }

    @Test
    fun noRequestForEmptySpokenText() {
        assertTrue(SpokenText.phrases("  **  ").isEmpty())
    }
}
