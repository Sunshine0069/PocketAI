package com.example.pocketai.viewmodel

import com.example.pocketai.data.voice.SpokenText
import com.example.pocketai.model.VoiceOutputError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow

/** A slow speaker can skip intermediate drafts, but never any text in the latest draft. */
internal class StreamingSpeech(
    scope: CoroutineScope,
    play: suspend (Flow<String>) -> VoiceOutputError?,
    onFailure: (VoiceOutputError) -> Unit = {},
    quickStart: Boolean = false,
) {
    private val drafts = Channel<String>(Channel.CONFLATED)
    private val playback = scope.async {
        try {
            val phrases = SpokenText.stream(drafts.receiveAsFlow(), quickStart)
                .flowOn(Dispatchers.Default).buffer(1)
            val error = try {
                play(phrases)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                VoiceOutputError.SYNTHESIS_FAILED
            }
            if (error != null) onFailure(error)
            error
        } finally {
            drafts.cancel()
        }
    }

    fun publish(draft: String) {
        drafts.trySend(draft)
    }

    fun finish() {
        drafts.close()
    }

    suspend fun await(): VoiceOutputError? = playback.await()

    fun cancel() {
        playback.cancel()
        drafts.cancel()
    }
}
