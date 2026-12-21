package com.example.pocketai.data.voice

import android.os.SystemClock
import android.content.res.AssetManager
import com.example.pocketai.domain.chat.SungVerse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import com.example.pocketai.domain.chat.HumSong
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeoutOrNull

/** Called on Main. Chat, voice conversations and settings previews share this playback policy. */
internal class ReplySpeaker(
    private val profiles: VoiceProfileRepository,
    private val system: TextToSpeechSpeaker,
    private val cloud: QwenSpeechClient,
    private val greetings: GreetingCache,
    private val offline: () -> Boolean = { false },
) {
    private var active: Job? = null
    private val mutableLevel = MutableStateFlow(0f)
    val level = mutableLevel.asStateFlow()

    suspend fun play(
        text: String,
        preview: VoiceProfile? = null,
        previewKey: String = "",
    ): VoiceOutputError? = playStream(SpokenText.phrases(text).asFlow(), preview, previewKey)

    suspend fun greet(text: String, onStart: () -> Unit): VoiceOutputError? {
        val spoken = spokenGreeting(text)
        var started = false
        suspend fun attempt(profile: VoiceProfile?): VoiceOutputError? {
            var result: VoiceOutputError? = VoiceOutputError.SYNTHESIS_FAILED
            withTimeoutOrNull(15_000L) {
                result = playStream(flowOf(spoken), profile, conversation = true, greeting = spoken) {
                    started = true
                    onStart()
                }
            }
            return result
        }
        val selected = try {
            profiles.selected()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            VoiceProfile.SOFT
        }
        val error = attempt(selected)
        return if (error != null && !started && selected.isCloud) attempt(VoiceProfile.SOFT) else error
    }

    suspend fun playStream(
        phrases: Flow<String>,
        preview: VoiceProfile? = null,
        previewKey: String = "",
        conversation: Boolean = false,
        greeting: String? = null,
        onStart: () -> Unit = {},
    ): VoiceOutputError? = coroutineScope {
        stop()
        val job = coroutineContext.job
        active = job
        try {
            val localOnly = offline()
            val profile = if (localOnly) VoiceProfile.SOFT else preview ?: profiles.selected()
            val cached = greeting?.let { greetings.read(profile, it) }
            if (cached != null) {
                PcmPlayer.play(flowOf(cached.pcm), conversation, onStart, cached.rate) { level ->
                    if (active === job) mutableLevel.value = level
                }
                return@coroutineScope null
            }
            val recording = greeting?.let { GreetingRecording() }
            val apiKey = if (profile.isCloud) {
                previewKey.trim().ifEmpty { profiles.readKey().orEmpty() }
                    .ifEmpty { return@coroutineScope VoiceOutputError.CLOUD_KEY }
            } else ""
            if (profile.isCloud) {
                recording?.begin(24_000)
                val audio = flow {
                    phrases.collect { phrase -> emitAll(cloud.stream(phrase, profile, apiKey)) }
                }.buffer(2)
                val playback = if (recording == null) audio else flow {
                    audio.collect { recording.append(it) }
                    val clip = recording.complete() ?: throw SpeechFailure(VoiceOutputError.CLOUD_FAILED)
                    emit(clip.pcm)
                }
                PcmPlayer.play(playback, conversation, onStart) { level ->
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
                            localOnly = localOnly,
                            recording = recording,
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
            if (greeting != null && recording != null) greetings.save(profile, greeting, recording)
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

    suspend fun sing(
        verse: SungVerse,
        accompaniment: Boolean,
        cacheDir: File,
        conversation: Boolean,
        onStart: () -> Unit,
    ): VoiceOutputError? = coroutineScope {
        stop()
        val job = coroutineContext.job
        active = job
        try {
            val localOnly = offline()
            val profile = if (localOnly) VoiceProfile.SOFT else profiles.selected()
            val key = SongCache.key(verse, "${profile.name}:$localOnly")
            val cached = withContext(Dispatchers.IO) { SongCache.read(cacheDir, key) }
            suspend fun render(): GreetingClip? {
                val capture = GreetingRecording()
                val clip = withTimeoutOrNull(30_000L) {
                    if (profile.isCloud) {
                        val key = profiles.readKey().orEmpty()
                        if (key.isBlank()) throw SpeechFailure(VoiceOutputError.CLOUD_KEY)
                        capture.begin(24_000)
                        cloud.stream(verse.lyrics, profile, key).collect { capture.append(it) }
                    } else {
                        val file = withContext(Dispatchers.IO) { File.createTempFile("verse-", ".wav", cacheDir) }
                        try {
                            val error = system.speakAndWait(
                                verse.lyrics, soft = profile == VoiceProfile.SOFT, localOnly = localOnly,
                                recording = capture, renderTo = file,
                            )
                            if (error != null) throw SpeechFailure(error)
                            return@withTimeoutOrNull capture.verse()
                                ?: withContext(Dispatchers.IO) { readVerseWave(file) }
                        } finally {
                            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
                        }
                    }
                    capture.verse()
                } ?: return null
                val vocal = withContext(Dispatchers.Default) { GreetingClip(clip.rate, singVerse(clip, verse)) }
                withContext(Dispatchers.IO) { SongCache.save(cacheDir, key, vocal) }
                return vocal
            }
            val vocal = cached ?: render() ?: return@coroutineScope VoiceOutputError.SYNTHESIS_FAILED
            val pcm = if (accompaniment) withContext(Dispatchers.Default) {
                addAccompaniment(vocal, verse)
            } else vocal.pcm
            PcmPlayer.play(flowOf(pcm), conversation, onStart, vocal.rate) { level ->
                if (active === job) mutableLevel.value = level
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

    suspend fun hum(
        song: HumSong,
        assets: AssetManager,
        conversation: Boolean,
        introduce: Boolean,
        onStart: () -> Unit,
    ): VoiceOutputError? {
        if (introduce) {
            // A missing TTS voice or a failed cloud request must not block the local clip.
            withTimeoutOrNull(6000L) {
                playStream(flowOf(song.style.intro), conversation = conversation, onStart = onStart)
            }
        }
        return coroutineScope {
            val job = coroutineContext.job
            job.ensureActive()
            active = job
            try {
                val audio = humAudio(song) { name ->
                    assets.open("humming/$name.pcm").use { it.readBytes() }
                }
                PcmPlayer.play(audio, conversation, onStart) { level ->
                    if (active === job) mutableLevel.value = level
                }
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                VoiceOutputError.SYNTHESIS_FAILED
            } finally {
                if (active === job) {
                    active = null
                    mutableLevel.value = 0f
                }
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
