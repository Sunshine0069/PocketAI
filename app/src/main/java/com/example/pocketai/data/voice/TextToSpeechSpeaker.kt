package com.example.pocketai.data.voice

import android.content.Context
import android.media.AudioFormat
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.pocketai.model.VoiceOutputError
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.minutes

class TextToSpeechSpeaker(context: Context) {
    private val applicationContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var textToSpeech: TextToSpeech? = null
    private var isInitializing = false
    private var isReady = false
    private var isDestroyed = false
    private var pendingText: String? = null
    private var initGeneration: Int = 0

    private var requireLocal = false
    private var synthesisFile: java.io.File? = null
    private var softVoice = false
    private var conversationAudio = false
    private var defaultChinese: Voice? = null
    private var femaleChinese: Voice? = null
    @Volatile private var activeUtterance: String? = null
    @Volatile private var greeting: GreetingRecording? = null
    private var onRange: ((Int) -> Unit)? = null
    private var onPlaybackStart: (() -> Unit)? = null
    private var completion: CompletableDeferred<VoiceOutputError?>? = null

    internal suspend fun speakAndWait(
        text: String,
        soft: Boolean = false,
        localOnly: Boolean = false,
        conversation: Boolean = false,
        onRangeStart: ((Int) -> Unit)? = null,
        recording: GreetingRecording? = null,
        renderTo: java.io.File? = null,
        onStart: () -> Unit = {},
    ): VoiceOutputError? {
        stop()
        if (isDestroyed || text.isBlank()) return VoiceOutputError.SYNTHESIS_FAILED
        softVoice = soft
        requireLocal = localOnly
        conversationAudio = conversation
        greeting = recording
        synthesisFile = renderTo
        onRange = onRangeStart
        onPlaybackStart = onStart
        val result = CompletableDeferred<VoiceOutputError?>()
        completion = result
        try {
            speak(text)
            // A disconnected engine may never send its terminal callback.
            return withTimeout(3.minutes) { result.await() }
        } catch (_: TimeoutCancellationException) {
            return VoiceOutputError.SYNTHESIS_FAILED
        } finally {
            if (completion === result) stop()
        }
    }

    private fun finish(error: VoiceOutputError?) {
        synthesisFile = null
        activeUtterance = null
        greeting = null
        onPlaybackStart = null
        onRange = null
        val waiting = completion
        completion = null
        waiting?.complete(error)
    }

    private fun speak(text: String) {
        val utterance = text.trim()

        if (isReady) {
            speakNow(utterance)
            return
        }

        pendingText = utterance
        if (!isInitializing) {
            initialize()
        }
    }

    fun stop() {
        synthesisFile = null
        activeUtterance = null
        greeting = null
        onPlaybackStart = null
        onRange = null
        completion?.cancel()
        completion = null
        pendingText = null
        if (!isReady) {
            return
        }
        try {
            textToSpeech?.stop()
        } catch (_: RuntimeException) {
            // Ignore stop failures from a disconnected TTS service.
        }
    }

    fun release() {
        if (isDestroyed) {
            return
        }
        stop()
        initGeneration++
        isInitializing = false
        isReady = false
        pendingText = null
        val tts = textToSpeech
        textToSpeech = null
        shutdownQuietly(tts)
    }

    fun destroy() {
        if (isDestroyed) {
            return
        }
        release()
        isDestroyed = true
    }

    private fun initialize() {
        isInitializing = true
        val generation = ++initGeneration
        try {
            textToSpeech = TextToSpeech(applicationContext) { status ->
                // Post to the main thread so the instance is assigned before init is handled.
                mainHandler.post {
                    if (generation == initGeneration) {
                        handleInitResult(status)
                    }
                }
            }
        } catch (_: RuntimeException) {
            textToSpeech = null
            isInitializing = false
            pendingText = null
            finish(VoiceOutputError.NOT_AVAILABLE)
        }
    }

    private fun handleInitResult(status: Int) {
        if (isDestroyed) {
            return
        }
        val tts = textToSpeech
        if (status != TextToSpeech.SUCCESS || tts == null) {
            releaseCurrentInstance()
            finish(VoiceOutputError.NOT_AVAILABLE)
            return
        }

        val languageResult = try {
            tts.setLanguage(Locale.SIMPLIFIED_CHINESE)
        } catch (_: RuntimeException) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (
            languageResult == TextToSpeech.LANG_MISSING_DATA ||
            languageResult == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            releaseCurrentInstance()
            finish(VoiceOutputError.LANGUAGE_UNAVAILABLE)
            return
        }

        // Voice names are engine-specific. Unknown names keep the engine's Chinese default.
        defaultChinese = null
        femaleChinese = null
        try {
            defaultChinese = tts.voice
            femaleChinese = tts.voices.orEmpty()
                .filter { voice ->
                    !voice.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty() &&
                        isChineseFemaleVoice(voice.name, voice.locale)
                }
                .maxByOrNull { it.quality }
        } catch (_: RuntimeException) {
            // Some vendor engines support setLanguage but not voice enumeration.
        }
        val registered = try {
            tts.setOnUtteranceProgressListener(utteranceProgressListener) == TextToSpeech.SUCCESS
        } catch (_: RuntimeException) {
            false
        }
        if (!registered) {
            releaseCurrentInstance()
            finish(VoiceOutputError.NOT_AVAILABLE)
            return
        }
        isInitializing = false
        isReady = true
        val queuedText = pendingText
        pendingText = null
        if (!queuedText.isNullOrEmpty()) {
            speakNow(queuedText)
        }
    }

    private fun releaseCurrentInstance() {
        val tts = textToSpeech
        textToSpeech = null
        isInitializing = false
        isReady = false
        pendingText = null
        shutdownQuietly(tts)
    }

    private fun speakNow(utterance: String) {
        val tts = textToSpeech ?: return
        val utteranceId = UUID.randomUUID().toString()
        activeUtterance = utteranceId
        val result = try {
            val preferred = if (softVoice) femaleChinese ?: defaultChinese else defaultChinese
            val selected = if (!requireLocal) preferred else {
                (listOfNotNull(preferred) + tts.voices.orEmpty()).firstOrNull {
                    it.locale.language == "zh" && !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                } ?: return finish(VoiceOutputError.LANGUAGE_UNAVAILABLE)
            }
            if (selected != null) {
                try {
                    if (selected != tts.voice) tts.setVoice(selected)
                } catch (_: RuntimeException) {
                    // A voice pack can be removed while a session is active.
                }
            }
            if (requireLocal && (tts.voice != selected || tts.voice?.isNetworkConnectionRequired != false)) {
                return finish(VoiceOutputError.LANGUAGE_UNAVAILABLE)
            }
            val attributes = tts.setAudioAttributes(speechAttributes(conversationAudio))
            if (conversationAudio && attributes != TextToSpeech.SUCCESS) {
                finish(VoiceOutputError.SYNTHESIS_FAILED)
                return
            }
            tts.setSpeechRate(if (softVoice) 0.95f else 1f)
            tts.setPitch(if (softVoice) 1.05f else 1f)
            val file = synthesisFile
            if (file != null) tts.synthesizeToFile(utterance, android.os.Bundle(), file, utteranceId)
            else tts.speak(
                utterance,
                TextToSpeech.QUEUE_FLUSH,
                null,
                utteranceId,
            )
        } catch (_: RuntimeException) {
            TextToSpeech.ERROR
        }
        if (result == TextToSpeech.ERROR) {
            finish(VoiceOutputError.SYNTHESIS_FAILED)
        }
    }

    private fun shutdownQuietly(tts: TextToSpeech?) {
        if (tts == null) {
            return
        }
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: RuntimeException) {
            // The TTS service may already be disconnected.
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    private val utteranceProgressListener = object : UtteranceProgressListener() {
        override fun onBeginSynthesis(utteranceId: String?, sampleRateInHz: Int, audioFormat: Int, channelCount: Int) {
            val capture = greeting ?: return
            if (utteranceId != null && activeUtterance == utteranceId &&
                channelCount == 1 && audioFormat == AudioFormat.ENCODING_PCM_16BIT
            ) capture.begin(sampleRateInHz)
        }

        override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) {
            val capture = greeting ?: return
            if (utteranceId != null && activeUtterance == utteranceId && audio != null) capture.append(audio)
        }

        override fun onStart(utteranceId: String?) {
            mainHandler.post {
                if (utteranceId != null && activeUtterance == utteranceId) {
                    onPlaybackStart?.invoke()
                    onPlaybackStart = null
                }
            }
        }

        override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
            mainHandler.post {
                if (utteranceId != null && activeUtterance == utteranceId) onRange?.invoke(start)
            }
        }

        override fun onDone(utteranceId: String?) = completed(utteranceId, null)

        override fun onError(utteranceId: String?) =
            completed(utteranceId, VoiceOutputError.SYNTHESIS_FAILED)

        override fun onError(utteranceId: String?, errorCode: Int) = onError(utteranceId)

        override fun onStop(utteranceId: String?, interrupted: Boolean) = onError(utteranceId)

        private fun completed(id: String?, error: VoiceOutputError?) {
            mainHandler.post {
                if (id != null && activeUtterance == id) finish(error)
            }
        }
    }
}
