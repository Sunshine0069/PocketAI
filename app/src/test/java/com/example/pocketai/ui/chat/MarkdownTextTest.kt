package com.example.pocketai.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTextTest {
    @Test
    fun headingEmphasisAndListsAreFormatted() {
        val result = markdownText("# 标题\n\n3. **重点**\n4. 正文", Color.Gray)
        assertEquals("标题\n\n3. 重点\n4. 正文", result.text)
        assertTrue(result.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
    }

    @Test
    fun fencedCodeKeepsWhitespaceAndMarkup() {
        val result = markdownText("```kt\n  **x**\n  y\n```", Color.Gray)
        assertEquals("  **x**\n  y", result.text)
        assertTrue(result.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
    }

    @Test
    fun imageUsesAltTextAndLinksDisplayTheirDestination() {
        val result = markdownText("![图](https://example.org/i) [站点](https://example.org)", Color.Gray)
        assertEquals("图 站点 (https://example.org)", result.text)
    }
}
