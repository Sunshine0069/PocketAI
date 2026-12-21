package com.example.pocketai.data.voice

import com.example.pocketai.data.repository.ScoreFile
import com.example.pocketai.domain.chat.SongRequest
import com.example.pocketai.ui.voice.XiaoYueExpression
import com.example.pocketai.ui.voice.expressionFor
import com.example.pocketai.viewmodel.VoiceStage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SongBookTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun shortVocalCannotBecomeAnIncompleteGreeting() {
        val capture = GreetingRecording()
        capture.begin(24000)
        capture.append(ByteArray(48000))
        assertNull(capture.complete())
        assertEquals(48000, capture.verse()!!.pcm.size)
    }

    @Test fun importedScoreMatchesVoiceAndTitle() {
        val track = ScoreFile.parse("\uFEFF" + ScoreFile.example.replace("\n", "\r\n"))
        assertEquals(3, track.verse!!.beats.last())
        assertEquals(track, SongRequest.parse("给我唱几句《月光船》", listOf(track)))
        assertEquals(track, SongRequest.parse("清唱月光船", listOf(track)))
        assertEquals(track, SongRequest.parse("带伴奏唱月光船", listOf(track)))
        for (song in SongRequest.builtIns) {
            assertEquals(song, SongRequest.parse("唱" + song.title))
            assertEquals(XiaoYueExpression.Singing, expressionFor(VoiceStage.Speaking, "", song.caption))
            assertNotEquals(XiaoYueExpression.Singing, expressionFor(VoiceStage.Listening, "", song.caption))
        }
    }

    @Test fun rejectsMalformedScoresBeforeSaving() {
        for (bad in listOf("空", ScoreFile.example + " 64", ScoreFile.example.replace("60 ", "100 "),
            ScoreFile.example.replace(":3", ":0"), ScoreFile.example.replace("月光船", "小幸运"))) {
            assertTrue(runCatching { ScoreFile.parse(bad) }.isFailure)
        }
    }

    @Test fun accompanimentDoesNotModifyCachedAudio() = runBlocking {
        val verse = ScoreFile.parse(ScoreFile.example).verse!!
        val original = GreetingClip(24000, ByteArray(24000 * 4))
        val backing = addAccompaniment(original, verse)
        assertEquals(original.pcm.size, backing.size)
        assertTrue(backing.any { it.toInt() != 0 })
        assertTrue(original.pcm.all { it.toInt() == 0 })
    }

    @Test fun cacheRejectsCorruptionAndSeparatesProfilesAndScores() {
        val verse = ScoreFile.parse(ScoreFile.example).verse!!
        val key = SongCache.key(verse, "soft")
        assertNotEquals(key, SongCache.key(verse, "cloud"))
        assertNotEquals(key, SongCache.key(verse.copy(beats = verse.beats.reversed()), "soft"))
        val data = GreetingClip(24000, ByteArray(8192) { it.toByte() })
        SongCache.save(folder.root, key, data)
        assertArrayEquals(data.pcm, SongCache.read(folder.root, key)!!.pcm)
        folder.root.resolve("songs/$key.pcm").appendBytes(byteArrayOf(1))
        assertNull(SongCache.read(folder.root, key))
        SongCache.clear(folder.root)
        assertTrue(folder.root.resolve("songs").listFiles()!!.isEmpty())
    }
}
