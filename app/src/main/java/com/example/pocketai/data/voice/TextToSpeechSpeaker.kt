package com.example.pocketai.data.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.pocketai.model.VoiceOutputError
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class TextToSpeechSpeaker(context: Context) {
    private val applicationContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _errors = MutableSharedFlow<VoiceOutputError>(extraBufferCapacity = 4)
    val errors: Flow<VoiceOutputError> = _errors.asSharedFlow()

    private var textToSpeech: TextToSpeech? = null
    private var isInitializing = false
    private var isReady = false
    private var isDestroyed = false
    private var pendingText: String? = null
    private var initGeneration: Int = 0

    fun speak(text: String) {
        if (isDestroyed) {
            return
        }
        val utterance = text.trim()
        if (utterance.isEmpty()) {
            return
        }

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
            _errors.tryEmit(VoiceOutputError.NOT_AVAILABLE)
        }
    }

    private fun handleInitResult(status: Int) {
        if (isDestroyed) {
            return
        }
        val tts = textToSpeech
        if (status != TextToSpeech.SUCCESS || tts == null) {
            releaseCurrentInstance()
            _errors.tryEmit(VoiceOutputError.NOT_AVAILABLE)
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
            _errors.tryEmit(VoiceOutputError.LANGUAGE_UNAVAILABLE)
            return
        }

        tts.setOnUtteranceProgressListener(utteranceProgressListener)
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
        val result = try {
            tts.speak(
                utterance,
                TextToSpeech.QUEUE_FLUSH,
                null,
                utteranceId,
            )
        } catch (_: RuntimeException) {
            TextToSpeech.ERROR
        }
        if (result == TextToSpeech.ERROR) {
            _errors.tryEmit(VoiceOutputError.SYNTHESIS_FAILED)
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
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) = Unit

        override fun onError(utteranceId: String?) {
            _errors.tryEmit(VoiceOutputError.SYNTHESIS_FAILED)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            _errors.tryEmit(VoiceOutputError.SYNTHESIS_FAILED)
        }
    }
}
