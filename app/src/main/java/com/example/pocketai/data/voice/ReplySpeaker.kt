package com.example.pocketai.data.voice

import android.os.SystemClock
import com.example.pocketai.data.network.QwenSpeechClient
import com.example.pocketai.data.network.SpeechFailure
import com.example.pocketai.data.repository.VoiceProfileRepository
import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.model.VoiceProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** Called on Main. Chat, voice conversations and settings previews share this playback policy. */
internal class ReplySpeaker(
    private val profiles: VoiceProfileRepository,
    private val system: TextToSpeechSpeaker,
    private val cloud: QwenSpeechClient,
) {
    private var active: Job? = null
    private val mutableLevel = MutableStateFlow(0f)
    val level = mutableLevel.asStateFlow()

    suspend fun play(
        text: String,
        preview: VoiceProfile? = null,
        previewKey: String = "",
    ): VoiceOutputError? = playStream(SpokenText.phrases(text).asFlow(), preview, previewKey)

    suspend fun playStream(
        phrases: Flow<String>,
        preview: VoiceProfile? = null,
        previewKey: String = "",
        conversation: Boolean = false,
        onStart: () -> Unit = {},
    ): VoiceOutputError? = coroutineScope {
        stop()
        val job = coroutineContext.job
        active = job
        try {
            val profile = preview ?: profiles.selected()
            val apiKey = if (profile.isCloud) {
                previewKey.trim().ifEmpty { profiles.readKey().orEmpty() }
                    .ifEmpty { return@coroutineScope VoiceOutputError.CLOUD_KEY }
            } else ""
            if (profile.isCloud) {
                val audio = flow {
                    phrases.collect { phrase ->
                        emitAll(cloud.stream(phrase, profile, apiKey))
                    }
                }.buffer(2)
                PcmPlayer.play(audio, conversation, onStart) { level ->
                    if (active === job) mutableLevel.value = level
                }
            } else {
                var first = true
                phrases.collect { phrase ->
                    job.ensureActive()
                    var meter: Job? = null
                    var start = 0
                    var since = 0L
                    val error = try {
                        system.speakAndWait(
                            phrase,
                            soft = profile == VoiceProfile.SOFT,
                            conversation = conversation,
                            onRangeStart = { index ->
                                if (index in phrase.indices) {
                                    start = index
                                    since = SystemClock.uptimeMillis()
                                }
                            },
                        ) {
                            if (first) {
                                first = false
                                onStart()
                            }
                            if (conversation && active === job) {
                                since = SystemClock.uptimeMillis()
                                meter = launch {
                                    while (isActive && active === job) {
                                        val elapsed = SystemClock.uptimeMillis() - since
                                        mutableLevel.value = syllableLevel(phrase, start, elapsed)
                                        delay(32)
                                    }
                                }
                            }
                        }
                    } finally {
                        meter?.cancel()
                        if (active === job) mutableLevel.value = 0f
                    }
                    if (error != null) throw SpeechFailure(error)
                }
            }
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SpeechFailure) {
            failure.reason
        } catch (_: Exception) {
            VoiceOutputError.SYNTHESIS_FAILED
        } finally {
            if (active === job) {
                active = null
                mutableLevel.value = 0f
            }
        }
    }

    fun stop() {
        active?.cancel()
        active = null
        mutableLevel.value = 0f
        system.stop()
    }

    fun release() {
        stop()
        system.release()
    }

    fun destroy() {
        stop()
        system.destroy()
    }
}
