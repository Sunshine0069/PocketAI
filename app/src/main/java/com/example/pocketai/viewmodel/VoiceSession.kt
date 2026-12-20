package com.example.pocketai.viewmodel

import com.example.pocketai.data.voice.VoiceInputEvent
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutputError
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class VoiceStage { Ready, Listening, Thinking, Speaking, Resuming, Muted }

internal data class VoiceState(
    val stage: VoiceStage = VoiceStage.Ready,
    val question: String = "",
    val answer: String = "",
    val awaitingConsent: Boolean = false,
    val capturing: Boolean = false,
    val recognizingOpening: Boolean = false,
    val repeatOpening: Boolean = false,
    val inputError: VoiceInputError? = null,
    val outputError: VoiceOutputError? = null,
    val aiError: AiError? = null,
)

/** One foreground conversation. Each turn owns one recognizer and waits for playback to finish. */
internal class VoiceSession(
    private val listen: suspend (onPartial: (String) -> Unit) -> VoiceInputEvent,
    private val reply: suspend (String) -> String?,
    private val awaitPlayback: suspend () -> VoiceOutputError?,
    private val settleMillis: Long = 450L,
    private val playbackDelay: () -> Long = { settleMillis },
) {
    private val mutableState = MutableStateFlow(VoiceState())
    val state = mutableState.asStateFlow()

    private var consent: CompletableDeferred<Boolean>? = null

    fun playbackStarted() {
        val current = mutableState.value
        if (current.stage == VoiceStage.Thinking) {
            mutableState.value = current.copy(stage = VoiceStage.Speaking)
        }
    }

    suspend fun requestCloudConsent(): Boolean {
        val decision = CompletableDeferred<Boolean>()
        consent = decision
        mutableState.value = mutableState.value.copy(awaitingConsent = true)
        try {
            return decision.await()
        } finally {
            if (consent === decision) {
                consent = null
                mutableState.value = mutableState.value.copy(awaitingConsent = false)
            }
        }
    }

    fun decideCloudConsent(allow: Boolean) {
        consent?.complete(allow)
    }

    fun reset(muted: Boolean = false) {
        consent?.cancel()
        consent = null
        mutableState.value = VoiceState(if (muted) VoiceStage.Muted else VoiceStage.Ready)
    }

    fun captureOpening() {
        mutableState.value = VoiceState(VoiceStage.Listening, capturing = true)
    }

    suspend fun resumeAfterInterrupt(waitForReply: suspend () -> Unit) {
        mutableState.value = VoiceState(VoiceStage.Resuming)
        waitForReply()
        delay(minOf(180L, settleMillis).milliseconds)
        run()
    }

    suspend fun run(opening: (suspend () -> VoiceInputEvent?)? = null) {
        var first = opening
        var retryOpening = false
        var silenceCount = 0
        var previousAnswer = ""
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val initial = first
                first = null
                val result = if (initial != null) {
                    mutableState.value = VoiceState(VoiceStage.Listening, recognizingOpening = true)
                    val captured = initial()
                    currentCoroutineContext().ensureActive()
                    if (captured == null) {
                        retryOpening = true
                        continue
                    }
                    captured
                } else {
                    mutableState.value = VoiceState(
                        VoiceStage.Listening, answer = previousAnswer, repeatOpening = retryOpening,
                    )
                    retryOpening = false
                    listen { partial ->
                        mutableState.value = VoiceState(VoiceStage.Listening, question = partial)
                    }
                }
                currentCoroutineContext().ensureActive()
                val question = (result as? VoiceInputEvent.FinalResult)?.text.orEmpty().trim()
                if (question.isEmpty()) {
                    val error = (result as? VoiceInputEvent.Error)?.error ?: VoiceInputError.NO_MATCH
                    if (error == VoiceInputError.NO_MATCH && ++silenceCount < 3) {
                        mutableState.value = VoiceState(VoiceStage.Resuming, answer = previousAnswer)
                        delay(settleMillis.milliseconds)
                        continue
                    }
                    mutableState.value = VoiceState(inputError = error, answer = previousAnswer)
                    return
                }
                silenceCount = 0
                mutableState.value = VoiceState(VoiceStage.Thinking, question)
                val answer = reply(question)
                currentCoroutineContext().ensureActive()
                if (answer == null) {
                    reset()
                    return
                }
                previousAnswer = answer
                // Playback may have started before the final text was saved.
                val answered = mutableState.value.copy(answer = answer)
                mutableState.value = answered
                val failure = awaitPlayback()
                currentCoroutineContext().ensureActive()
                if (failure != null) {
                    mutableState.value = answered.copy(stage = VoiceStage.Ready, outputError = failure)
                    return
                }
                // Avoid capturing the tail of speaker output in the next recognition round.
                mutableState.value = answered.copy(stage = VoiceStage.Resuming)
                delay(playbackDelay().milliseconds)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: AiException) {
            mutableState.value = mutableState.value.copy(stage = VoiceStage.Ready, aiError = failure.error)
        } catch (_: Exception) {
            mutableState.value = VoiceState(aiError = AiError(AiErrorKind.UNKNOWN))
        }
    }
}
