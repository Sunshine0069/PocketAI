package com.example.pocketai.ui.voice

import com.example.pocketai.data.voice.VoiceInputEvent
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.viewmodel.VoiceSession
import com.example.pocketai.viewmodel.VoiceStage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStageTest {
    @Test
    fun handsFreeWaitsThroughSilenceAndStillStopsOnNetworkFailure() = runBlocking {
        var calls = 0
        val questions = mutableListOf<String>()
        val session = VoiceSession(
            listen = {
                when (++calls) {
                    1, 2, 3 -> VoiceInputEvent.Error(VoiceInputError.NO_MATCH)
                    4 -> VoiceInputEvent.FinalResult("北京天气")
                    else -> VoiceInputEvent.Error(VoiceInputError.NETWORK)
                }
            },
            reply = { questions.add(it); "晴" },
            awaitPlayback = { null },
            handsFree = { true },
            settleMillis = 0,
        )
        session.run()
        assertEquals(listOf("北京天气"), questions)
        assertEquals(VoiceInputError.NETWORK, session.state.value.inputError)
    }

    @Test
    fun interruptedOpeningIsConsumedOnceBeforeNormalListening() = runBlocking {
        val calls = mutableListOf<String>()
        val session = VoiceSession(
            listen = {
                calls.add("listen")
                VoiceInputEvent.Error(VoiceInputError.NETWORK)
            },
            reply = { calls.add(it); "新回答" },
            awaitPlayback = { calls.add("drain"); null },
            settleMillis = 0,
        )
        session.captureOpening()
        assertTrue(session.state.value.capturing)
        session.run {
            assertTrue(session.state.value.recognizingOpening)
            VoiceInputEvent.FinalResult("换个话题吧")
        }
        assertEquals(listOf("换个话题吧", "drain", "listen"), calls)
    }

    @Test
    fun ignoredOpeningRequestsFreshSpeechWithoutSendingAnyFragments() = runBlocking {
        lateinit var session: VoiceSession
        session = VoiceSession(
            listen = {
                assertTrue(session.state.value.repeatOpening)
                VoiceInputEvent.Error(VoiceInputError.BUSY)
            },
            reply = { error("Unexpected send") },
            awaitPlayback = { error("Unexpected playback") },
        )
        session.run { null }
        assertEquals(VoiceInputError.BUSY, session.state.value.inputError)
    }

    @Test
    fun hangingUpDuringOpeningRecognitionCancelsTheRequest() = runBlocking {
        val session = VoiceSession(
            listen = { error("Unexpected microphone restart") },
            reply = { error("Unexpected send") },
            awaitPlayback = { error("Unexpected playback") },
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.run { awaitCancellation() } }
        assertTrue(session.state.value.recognizingOpening)
        job.cancelAndJoin()
        session.reset()
        assertEquals(VoiceStage.Ready, session.state.value.stage)
    }

    @Test
    fun twoRoundsSendOnlyFinalResultsAndWaitForPlayback() = runBlocking {
        val calls = mutableListOf<String>()
        val playback = CompletableDeferred<Unit>()
        var count = 0
        lateinit var session: VoiceSession
        session = VoiceSession(
            listen = { partial ->
                if (++count > 2) VoiceInputEvent.Error(VoiceInputError.NETWORK)
                else {
                    partial("半句")
                    assertEquals("半句", session.state.value.question)
                    VoiceInputEvent.FinalResult(" 问题$count ")
                }
            },
            reply = {
                assertEquals(VoiceStage.Thinking, session.state.value.stage)
                calls.add(it)
                session.playbackStarted()
                calls.add("回答$count")
                "回答$count"
            },
            awaitPlayback = {
                playback.await()
                null
            },
            settleMillis = 0,
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.run() }
        assertEquals(VoiceStage.Speaking, session.state.value.stage)
        assertEquals(1, count)
        playback.complete(Unit)
        job.join()
        assertEquals(listOf("问题1", "回答1", "问题2", "回答2"), calls)
        assertEquals(VoiceInputError.NETWORK, session.state.value.inputError)
    }

    @Test
    fun silenceAndBlankResultsStopAfterThreeAttempts() = runBlocking {
        var count = 0
        val session = VoiceSession(
            listen = {
                if (++count == 1) VoiceInputEvent.FinalResult(" ")
                else VoiceInputEvent.Error(VoiceInputError.NO_MATCH)
            },
            reply = { error("Silence must not be sent") },
            awaitPlayback = { error("Unexpected playback") },
            settleMillis = 0,
        )
        session.run()
        assertEquals(3, count)
        assertEquals(VoiceInputError.NO_MATCH, session.state.value.inputError)
        assertEquals(VoiceStage.Ready, session.state.value.stage)
    }

    @Test
    fun muteCancelsListeningAndDiscardsPartialText() = runBlocking {
        var released = false
        val session = VoiceSession(
            listen = { partial ->
                try {
                    partial("不发送")
                    awaitCancellation()
                } finally {
                    released = true
                }
            },
            reply = { error("Unexpected send") },
            awaitPlayback = { error("Unexpected playback") },
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.run() }
        assertEquals(VoiceStage.Listening, session.state.value.stage)
        job.cancelAndJoin()
        session.reset(muted = true)
        assertTrue(released)
        assertEquals(VoiceStage.Muted, session.state.value.stage)
        assertEquals("", session.state.value.question)
    }

    @Test
    fun rejectingHistoryConsentStopsBeforeSending() = runBlocking {
        lateinit var session: VoiceSession
        session = VoiceSession(
            listen = { VoiceInputEvent.FinalResult("历史") },
            reply = { if (session.requestCloudConsent()) error("Unexpected consent") else null },
            awaitPlayback = { error("Unexpected playback") },
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.run() }
        assertTrue(session.state.value.awaitingConsent)
        session.decideCloudConsent(false)
        job.join()
        assertFalse(session.state.value.awaitingConsent)
        assertEquals(VoiceStage.Ready, session.state.value.stage)
    }

    @Test
    fun playbackFailureLeavesAnswerVisibleAndMicOff() = runBlocking {
        val session = VoiceSession(
            listen = { VoiceInputEvent.FinalResult("你好") },
            reply = { "你好呀" },
            awaitPlayback = { VoiceOutputError.SYNTHESIS_FAILED },
        )
        session.run()
        assertEquals(VoiceStage.Ready, session.state.value.stage)
        assertEquals("你好呀", session.state.value.answer)
        assertEquals(VoiceOutputError.SYNTHESIS_FAILED, session.state.value.outputError)
    }

    @Test
    fun failedReplyDoesNotRestartOrSpeak() = runBlocking {
        val session = VoiceSession(
            listen = { VoiceInputEvent.FinalResult("问题") },
            reply = { throw AiException(AiError(AiErrorKind.TIMEOUT)) },
            awaitPlayback = { error("Unexpected playback") },
        )
        session.run()
        assertEquals(AiErrorKind.TIMEOUT, session.state.value.aiError?.kind)
        assertEquals(VoiceStage.Ready, session.state.value.stage)
    }

    @Test
    fun interruptedReplyMustFinishBeforeTheMicReopens() = runBlocking {
        val finished = CompletableDeferred<Unit>()
        var listens = 0
        val session = VoiceSession(
            listen = {
                listens++
                VoiceInputEvent.Error(VoiceInputError.BUSY)
            },
            reply = { error("Unexpected send") },
            awaitPlayback = { error("Unexpected playback") },
            settleMillis = 0,
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            session.resumeAfterInterrupt { finished.await() }
        }
        assertEquals(VoiceStage.Resuming, session.state.value.stage)
        assertEquals(0, listens)
        finished.complete(Unit)
        job.join()
        assertEquals(1, listens)
    }

    @Test
    fun hangingUpDuringPlaybackPreventsAnotherListen() = runBlocking {
        var listens = 0
        lateinit var session: VoiceSession
        session = VoiceSession(
            listen = {
                listens++
                VoiceInputEvent.FinalResult("你好")
            },
            reply = {
                session.playbackStarted()
                "欢迎回来"
            },
            awaitPlayback = {
                awaitCancellation()
            },
            settleMillis = 0,
        )
        val job = launch(start = CoroutineStart.UNDISPATCHED) { session.run() }
        assertEquals(VoiceStage.Speaking, session.state.value.stage)
        job.cancelAndJoin()
        session.reset()
        assertEquals(VoiceStage.Ready, session.state.value.stage)
        assertEquals(1, listens)
    }

    @Test
    fun disabledPlaybackKeepsLastSubtitleUntilNextQuestion() = runBlocking {
        var count = 0
        lateinit var session: VoiceSession
        session = VoiceSession(
            listen = {
                if (++count == 1) VoiceInputEvent.FinalResult("第一句")
                else {
                    assertEquals("字幕", session.state.value.answer)
                    VoiceInputEvent.Error(VoiceInputError.PERMISSION_DENIED)
                }
            },
            reply = { "字幕" },
            awaitPlayback = { null },
            settleMillis = 0,
        )
        session.run()
        assertEquals(2, count)
        assertEquals(VoiceInputError.PERMISSION_DENIED, session.state.value.inputError)
    }
}
