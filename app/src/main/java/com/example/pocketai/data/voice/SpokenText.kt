package com.example.pocketai.data.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Split at natural pauses before the service limit, without splitting a UTF-16 pair. */
internal object SpokenText {
    private val fence = Regex("(?s)```.*?(?:```|$)")
    private val link = Regex("!?\\[([^]]*)]\\([^)]*\\)")
    private val url = Regex("https?://[^\\s，。！？]+")
    private val decoration = Regex("(?m)^\\s{0,3}(?:#{1,6}|[-+>])\\s+|[*`]+")
    private const val LIMIT = 240
    private const val STREAM_LIMIT = 96

    // Drafts are cumulative and append-only. Advance the raw cursor before cleaning Markdown,
    // so a skipped UI refresh or a removed markup character cannot shift the next phrase.
    fun stream(drafts: Flow<String>, quickStart: Boolean = false): Flow<String> = flow {
        var consumed = 0
        var latest = ""
        drafts.collect { draft ->
            latest = draft
            while (consumed < draft.length) {
                val end = boundary(draft, consumed, quickStart && consumed == 0) ?: break
                for (phrase in phrases(draft.substring(consumed, end))) {
                    if (phrase.any { it.isLetterOrDigit() }) emit(phrase)
                }
                consumed = end
            }
        }
        // Only a normal close can flush an unterminated sentence.
        for (phrase in phrases(latest.substring(consumed))) {
            if (phrase.any { it.isLetterOrDigit() }) emit(phrase)
        }
    }

    private fun boundary(text: String, start: Int, firstVoicePhrase: Boolean): Int? {
        var i = start
        while (i < text.length) {
            val ch = text[i]
            when {
                text.startsWith("```", i) -> {
                    val end = text.indexOf("```", i + 3)
                    return if (end < 0) null else end + 3
                }
                ch == '[' -> {
                    val label = text.indexOf(']', i + 1)
                    if (label < 0 || label + 1 == text.length) return null
                    if (text[label + 1] == '(') {
                        val end = text.indexOf(')', label + 2)
                        if (end < 0) return null
                        i = end + 1
                        continue
                    }
                }
                // Wait for a split URL prefix before falling back to the length limit.
                ch == 'h' && text.length - i < 8 &&
                    ("https://".startsWith(text.substring(i)) || "http://".startsWith(text.substring(i))) -> return null
                text.startsWith("https://", i) || text.startsWith("http://", i) -> {
                    while (i < text.length && !text[i].isWhitespace() && text[i] !in "，。！？") i++
                    continue
                }
                ch in "。！？!?；;\n" -> return i + 1
                ch == '.' && text.getOrNull(i + 1)?.isWhitespace() == true -> return i + 1
                firstVoicePhrase && i - start >= 10 && ch in "，：" -> return i + 1
                i - start >= 22 && ch in "，,、：" -> return i + 1
                i - start + 1 >= STREAM_LIMIT && !ch.isHighSurrogate() && ch != '`' -> return i + 1
            }
            i++
        }
        return null
    }

    fun phrases(text: String): List<String> {
        val clean = text.replace(fence, "代码请查看屏幕。")
            .replace(link, "$1")
            .replace(url, "链接请查看屏幕")
            .replace(decoration, "")
            .trim()
        val phrases = mutableListOf<String>()
        var start = 0
        while (start < clean.length) {
            var end = minOf(start + LIMIT, clean.length)
            if (end < clean.length) {
                val pause = clean.lastIndexOfAny("。！？；\n.!?".toCharArray(), end - 1)
                val comma = clean.lastIndexOfAny("，、, ".toCharArray(), end - 1)
                end = when {
                    pause >= start + LIMIT / 3 -> pause + 1
                    comma >= start + LIMIT / 3 -> comma + 1
                    clean[end - 1].isHighSurrogate() -> end - 1
                    else -> end
                }
            }
            val phrase = clean.substring(start, end).trim()
            if (phrase.isNotEmpty()) phrases.add(phrase)
            start = end
        }
        return phrases
    }
}
