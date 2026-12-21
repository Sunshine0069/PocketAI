package com.example.pocketai.data.voice

import com.example.pocketai.model.VoiceProfile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GreetingCacheTest {
    @get:Rule val directory = TemporaryFolder()
    private val text = "华人牌，二零六零款手机傻妞为您服务，请问有什么可以帮您？"

    @Test
    fun lightPauseKeepsTheWholeGreetingInOneUtterance() {
        assertEquals("华人牌、二零六零款手机傻妞为您服务，请问有什么可以帮您？", spokenGreeting(text))
        assertEquals("您好，华人牌，手机", spokenGreeting("您好，华人牌，手机"))
        assertEquals(spokenGreeting(text), spokenGreeting(spokenGreeting(text)))
    }

    @Test
    fun longPauseCacheIsReplacedEvenWhenCaptionIsUnchanged() = runBlocking {
        val cache = GreetingCache(directory.root)
        val voice = VoiceProfile.SYSTEM
        cache.save(voice, text, recording(16000, ByteArray(128000)))
        val spoken = spokenGreeting(text)
        assertNull(cache.read(voice, spoken))
        val audio = ByteArray(128000) { 2 }
        cache.save(voice, spoken, recording(16000, audio))
        assertArrayEquals(audio, cache.read(voice, spoken)?.pcm)
        assertNull(cache.read(voice, text))
    }

    private fun recording(rate: Int, samples: ByteArray) = GreetingRecording().apply {
        begin(rate)
        append(samples)
    }

    @Test
    fun oldNumericGreetingIsNotReplayedAfterPronunciationChange() = runBlocking {
        val cache = GreetingCache(directory.root)
        val voice = VoiceProfile.SOFT
        val old = text.replace("二零六零", "2060")
        cache.save(voice, old, recording(16000, ByteArray(128000)))
        assertNull(cache.read(voice, text))
        val newAudio = ByteArray(128000) { 1 }
        cache.save(voice, text, recording(16000, newAudio))
        assertArrayEquals(newAudio, cache.read(voice, text)?.pcm)
        assertNull(cache.read(voice, old))
    }

    @Test
    fun reopenedCacheUsesOnlyMatchingVoiceAndText() = runBlocking {
        val bytes = ByteArray(144000) { it.toByte() }
        val cache = GreetingCache(directory.root)
        cache.save(VoiceProfile.SERENA, text, recording(24000, bytes))
        val reopened = GreetingCache(directory.root)
        val clip = checkNotNull(reopened.read(VoiceProfile.SERENA, text))
        assertEquals(24000, clip.rate)
        assertArrayEquals(bytes, clip.pcm)
        assertNull(cache.read(VoiceProfile.CHERRY, text))
        assertNull(cache.read(VoiceProfile.SERENA, "新台词"))
    }

    @Test
    fun corruptedOrTruncatedClipCanBeReplaced() = runBlocking {
        val cache = GreetingCache(directory.root)
        val voice = VoiceProfile.SOFT
        val samples = ByteArray(128000) { 1 }
        cache.save(voice, text, recording(16000, samples))
        val file = directory.root.listFiles()!!.single()
        file.writeBytes(file.readBytes().apply { this[lastIndex - 10] = 42 })
        assertNull(cache.read(voice, text))
        file.writeBytes(byteArrayOf(0))
        assertNull(cache.read(voice, text))
        cache.save(voice, text, recording(16000, samples))
        assertEquals(16000, cache.read(voice, text)?.rate)
    }

    @Test
    fun rejectsInvalidRateTruncatedSamplesAndUnboundedRecordings() {
        assertNull(recording(0, ByteArray(100000)).complete())
        assertNull(recording(24000, ByteArray(10)).complete())
        assertNull(recording(24000, ByteArray(120001)).complete())
        assertNull(recording(8000, ByteArray(320001)).complete())
    }
}
