package com.example.pocketai.data.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.example.pocketai.model.VoiceInputError
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface VoiceInputEvent {
    data class PartialResult(val text: String) : VoiceInputEvent

    data class FinalResult(val text: String) : VoiceInputEvent

    data class Error(val error: VoiceInputError) : VoiceInputEvent
}

class VoiceRecognizer(
    context: Context,
    private val languageTag: String = Locale.SIMPLIFIED_CHINESE.toLanguageTag(),
) {
    private val applicationContext = context.applicationContext
    private val _events = MutableSharedFlow<VoiceInputEvent>(extraBufferCapacity = 16)
    val events: Flow<VoiceInputEvent> = _events.asSharedFlow()

    private var recognizer: SpeechRecognizer? = null
    private var isRecognizing = false

    fun isAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(applicationContext)
    }

    fun startListening() {
        if (isRecognizing) {
            return
        }
        if (!isAvailable()) {
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.NOT_AVAILABLE))
            return
        }

        isRecognizing = true
        val speechRecognizer = try {
            recognizer ?: SpeechRecognizer
                .createSpeechRecognizer(applicationContext)
                .also { created ->
                    created.setRecognitionListener(listener)
                    recognizer = created
                }
        } catch (_: RuntimeException) {
            isRecognizing = false
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.UNKNOWN))
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        try {
            speechRecognizer.startListening(intent)
        } catch (_: SecurityException) {
            isRecognizing = false
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.PERMISSION_DENIED))
        } catch (_: RuntimeException) {
            isRecognizing = false
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.UNKNOWN))
        }
    }

    fun stopListening() {
        if (!isRecognizing) {
            return
        }
        recognizer?.stopListening()
    }

    fun cancel() {
        if (!isRecognizing) {
            return
        }
        isRecognizing = false
        recognizer?.cancel()
    }

    fun destroy() {
        cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            if (!isRecognizing) {
                return
            }
            val text = partialResults.extractBestResult() ?: return
            _events.tryEmit(VoiceInputEvent.PartialResult(text))
        }

        override fun onResults(results: Bundle?) {
            if (!isRecognizing) {
                return
            }
            isRecognizing = false
            val text = results.extractBestResult()
            if (text == null) {
                _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.NO_MATCH))
            } else {
                _events.tryEmit(VoiceInputEvent.FinalResult(text))
            }
        }

        override fun onError(error: Int) {
            if (!isRecognizing) {
                return
            }
            isRecognizing = false
            _events.tryEmit(VoiceInputEvent.Error(error.toVoiceInputError()))
        }
    }

    private fun Bundle?.extractBestResult(): String? {
        return this
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun Int.toVoiceInputError(): VoiceInputError = when (this) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceInputError.PERMISSION_DENIED
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceInputError.NO_MATCH
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> VoiceInputError.NETWORK
        SpeechRecognizer.ERROR_AUDIO -> VoiceInputError.AUDIO
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceInputError.BUSY
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> VoiceInputError.LANGUAGE_UNAVAILABLE
        else -> VoiceInputError.UNKNOWN
    }
}
