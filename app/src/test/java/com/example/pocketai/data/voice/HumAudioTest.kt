package com.example.pocketai.data.voice

import com.example.pocketai.domain.chat.HumComposer
import com.example.pocketai.domain.chat.HumIntent
import com.example.pocketai.domain.chat.HumStyle
import com.example.pocketai.viewmodel.ChatUiState
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HumAudioTest {
    @Test fun onlyDirectRequestsPlayAudio() {
        assertEquals(HumStyle.SWEET, HumIntent.parse("傻妞，给我唱首歌吧。", false))
        assertEquals(HumStyle.SWEET, HumIntent.parse("随便哼几句", false))
        assertEquals(HumStyle.BRIGHT, HumIntent.parse("来一首欢快的", false))
        assertEquals(HumStyle.SLEEP, HumIntent.parse("哄我睡觉", false))
        assertEquals(HumStyle.PLAYFUL, HumIntent.parse("唱得可爱一点", false))
        assertEquals(HumStyle.GENTLE, HumIntent.parse("哼一段温柔的小曲", false))
        for (text in listOf("我不开心", "不要唱歌", "你觉得唱歌难吗", "再来一首", "教我唱歌", "搜索唱歌技巧")) {
            assertNull(text, HumIntent.parse(text, false))
        }
        assertNotNull(HumIntent.parse("再来一首", true))
        assertTrue(ChatUiState(input = "哼个小曲", isSelectedEngineAvailable = false).canSend)
    }

    @Test fun encoreVariesTheMelodyWithoutChangingStyle() {
        val composer = HumComposer(Random(3))
        val first = composer.next(HumStyle.BRIGHT)
        val second = composer.next(HumStyle.SWEET, encore = true)
        assertEquals(first.style, second.style)
        assertNull(first.notes)
        assertNotNull(second.notes)
        assertNotEquals(second.notes, composer.next(HumStyle.BRIGHT, improvise = true).notes)
    }

    @Test fun packagedAndGeneratedClipsHavePlayablePcmAndFadeOut() = runBlocking {
        val composer = HumComposer(Random(7))
        for (style in HumStyle.entries) {
            repeat(2) {
                val song = composer.next(style)
                var frames = 0
                var peak = 0
                humAudio(song) { File("src/main/assets/humming/$it.pcm").readBytes() }.collect { chunk ->
                    assertEquals(0, chunk.size % 2)
                    frames += chunk.size / 2
                    for (i in chunk.indices step 2) {
                        val value = (chunk[i].toInt() and 255) or (chunk[i+1].toInt() shl 8)
                        peak = maxOf(peak, kotlin.math.abs(value))
                        if (i == chunk.size - 2) assertTrue(kotlin.math.abs(value) < 16)
                    }
                }
                assertTrue("$style frames=$frames", frames in 24000 * 4..24000 * 20)
                assertTrue("$style peak=$peak", peak in 5000..30000)
            }
        }
    }
}
