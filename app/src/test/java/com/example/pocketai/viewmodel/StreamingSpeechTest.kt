package com.example.pocketai.viewmodel

import com.example.pocketai.data.voice.SpokenText
import com.example.pocketai.model.VoiceOutputError
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingSpeechTest {
    @Test
    fun earlierPauseIsUsedOnlyForTheFirstVoicePhrase() = runBlocking {
        val first = "今天我们先从这一步开始，"
        val second = "后面的话仍然按句子朗读，避免断得太碎。"
        val drafts = flowOf(first, first + second)
        assertEquals(listOf(first, second), SpokenText.stream(drafts, quickStart = true).toList())
        assertEquals(
            listOf(first + "后面的话仍然按句子朗读，", "避免断得太碎。"),
            SpokenText.stream(drafts).toList(),
        )
    }

    @Test
    fun speaksBeforeTheModelCompletesAndFlushesTailOnce() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finishModel = CompletableDeferred<Unit>()
        val phrases = mutableListOf<String>()
        val speech = StreamingSpeech(this, play = { stream ->
            stream.collect {
                phrases.add(it)
                started.complete(Unit)
            }
            null
        })
        val producer = launch {
            StreamingReply().collect(flow {
                emit("你好！第二")
                finishModel.await()
                emit("句没有句号")
            }, speech::publish)
            speech.finish()
        }
        try {
            withTimeout(3.seconds) { started.await() }
            assertFalse(producer.isCompleted)
            assertEquals(listOf("你好！"), phrases)
            finishModel.complete(Unit)
            assertNull(withTimeout(3.seconds) { speech.await() })
            assertEquals(listOf("你好！", "第二句没有句号"), phrases)
        } finally {
            producer.cancel()
            speech.cancel()
        }
    }

    @Test
    fun slowPlayerConsumesEachSentenceOnceAcrossConflatedDrafts() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val played = mutableListOf<String>()
        val speech = StreamingSpeech(this, play = { stream ->
            stream.collect {
                played.add(it)
                started.complete(Unit)
                release.await()
            }
            null
        })
        speech.publish("一。")
        withTimeout(3.seconds) { started.await() }
        speech.publish("一。二")
        speech.publish("一。二！三")
        speech.publish("一。二！三？")
        speech.publish("一。二！三？")
        speech.finish()
        assertEquals(listOf("一。"), played)
        release.complete(Unit)
        withTimeout(3.seconds) { speech.await() }
        assertEquals(listOf("一。", "二！", "三？"), played)
    }

    @Test
    fun stopCancelsPlaybackAndDropsQueuedPhrasesAndTail() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val played = mutableListOf<String>()
        val speech = StreamingSpeech(this, play = { stream ->
            try {
                stream.collect {
                    played.add(it)
                    started.complete(Unit)
                    awaitCancellation()
                }
            } finally {
                stopped.complete(Unit)
            }
            null
        })
        speech.publish("首句。下一句。尾巴")
        withTimeout(3.seconds) { started.await() }
        speech.cancel()
        speech.publish("旧回调。")
        speech.finish()
        withTimeout(3.seconds) { stopped.await() }
        assertEquals(listOf("首句。"), played)
    }

    @Test
    fun speechFailureDoesNotFailOrRestartGeneration() = runBlocking {
        val failures = mutableListOf<VoiceOutputError>()
        val speech = StreamingSpeech(this, play = { VoiceOutputError.CLOUD_NETWORK }, onFailure = failures::add)
        assertEquals(VoiceOutputError.CLOUD_NETWORK, speech.await())
        val reply = StreamingReply().collect(flowOf("你好。", "继续生成"), speech::publish)
        speech.finish()
        assertEquals("你好。继续生成", reply)
        assertEquals(listOf(VoiceOutputError.CLOUD_NETWORK), failures)
    }

    @Test
    fun fencesLinksAndUrlsStayPrivateAcrossTokenBoundaries() = runBlocking {
        val text = "你好。\n```kt\nprint(123)！\n```\n[官网](https://example.org/a?x=1)。看 https://example.org/path?x=2！"
        val drafts = text.indices.map { text.take(it + 1) }
        val spoken = SpokenText.stream(drafts.asFlow()).toList().joinToString("")
        assertEquals("你好。代码请查看屏幕。官网。看 链接请查看屏幕！", spoken)
    }

    @Test
    fun lengthLimitNeverSplitsAPartialUrlPrefix() = runBlocking {
        val intro = "听".repeat(93)
        val full = intro + "https://example.org/abc?x=1。"
        val spoken = SpokenText.stream(full.indices.map { full.take(it + 1) }.asFlow()).toList()
        assertEquals(intro + "链接请查看屏幕。", spoken.joinToString(""))
    }

    @Test
    fun keepsDecimalsAndEmojiAndBoundsLongUnpunctuatedInput() = runBlocking {
        val text = "圆周率是3.14。" + "呀".repeat(95) + "🌷" + "好".repeat(160)
        val phrases = SpokenText.stream(flowOf(text)).toList()
        assertEquals("圆周率是3.14。", phrases.first())
        assertTrue(phrases.all { it.length <= 100 && !it.last().isHighSurrogate() })
        assertEquals(text, phrases.joinToString(""))
    }
}
