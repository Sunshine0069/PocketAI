package com.example.pocketai.data.voice

import com.example.pocketai.domain.chat.SongRequest
import com.example.pocketai.domain.chat.SungVerse
import com.example.pocketai.viewmodel.ChatUiState
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LyricMelodyTest {
    @Test fun readsMonoWaveAndRejectsTruncatedAudio() {
        val file = java.io.File.createTempFile("test-verse", ".wav")
        try {
            val wave = java.nio.ByteBuffer.allocate(16044).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            wave.put("RIFF".toByteArray()).putInt(16036).put("WAVEfmt ".toByteArray())
                .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
                .putShort(2).putShort(16).put("data".toByteArray()).putInt(16000)
            file.writeBytes(wave.array())
            assertEquals(16000, readVerseWave(file)?.pcm?.size)
            file.writeBytes(wave.array().copyOf(100))
            assertNull(readVerseWave(file))
        } finally {
            file.delete()
        }
    }

    @Test fun namedSongBypassesChatModel() {
        listOf("唱几句小幸运", "傻妞，给我唱几句《小幸运》吧", "唱一段田馥甄的小幸运。").forEach {
            assertEquals(it, SongRequest.LITTLE_LUCK, SongRequest.parse(it))
            assertTrue(ChatUiState(input = it, isSelectedEngineAvailable = false).canSend)
        }
        assertEquals(SongRequest.UNAVAILABLE, SongRequest.parse("唱几句《其他歌曲》"))
        listOf("不要唱小幸运", "小幸运是谁唱的", "给我哼几句", "唱首歌", "介绍一下小幸运").forEach {
            assertNull(it, SongRequest.parse(it))
        }
    }

    @Test fun pitchFollowsNotesAndExtendsSpeech() = runBlocking {
        val rate = 24000
        val audio = ByteArray(rate)
        repeat(rate / 2) { i ->
            val v = (13000 * sin(2 * PI * 200 * i / rate)).toInt()
            audio[2*i] = v.toByte()
            audio[2*i + 1] = (v shr 8).toByte()
        }
        val output = singVerse(GreetingClip(rate, audio), SungVerse("你好", listOf(60, 67)))
        assertTrue(output.size > audio.size)
        fun frequency(from: Int): Int {
            val frames = rate / 5
            return (from until from + frames).count {
                output[2*it + 1] < 0 && output[2*it + 3] >= 0
            } * 5
        }
        assertTrue(frequency(2200) in 245..280)
        assertTrue("Second note measured ${frequency(11500)} Hz", frequency(11500) in 370..410)
    }
}
