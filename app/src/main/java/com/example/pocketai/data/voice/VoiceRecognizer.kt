package com.example.pocketai.data.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.media.AudioFormat
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.pocketai.model.VoiceInputError
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.withTimeoutOrNull

// Visual range only. Recognition and end-of-speech decisions stay with the system.
internal fun displayLevel(rmsDb: Float): Float =
    if (rmsDb.isFinite()) (rmsDb / 12f).coerceIn(0f, 1f) else 0f

sealed interface VoiceInputEvent {
    data class PartialResult(val text: String) : VoiceInputEvent

    data class FinalResult(val text: String) : VoiceInputEvent

    data class Error(val error: VoiceInputError) : VoiceInputEvent
}

class VoiceRecognizer(
    context: Context,
    private val offline: () -> Boolean = { false },
    private val languageTag: String = Locale.SIMPLIFIED_CHINESE.toLanguageTag(),
) {
    private val applicationContext = context.applicationContext
    private val _events = MutableSharedFlow<VoiceInputEvent>(extraBufferCapacity = 16)
    val events: Flow<VoiceInputEvent> = _events.asSharedFlow()

    private var localRecognizer = false
    private var recognizer: SpeechRecognizer? = null
    private var isRecognizing = false
    private var rmsLevel = 0f
    internal val inputLevel: Float get() = if (isRecognizing) rmsLevel else 0f

    fun isAvailable(): Boolean {
        return if (offline()) SpeechRecognizer.isOnDeviceRecognitionAvailable(applicationContext)
        else SpeechRecognizer.isRecognitionAvailable(applicationContext)
    }

    // Use a fresh instance per conversation turn so late callbacks cannot enter the next turn.
    suspend fun recognizeOnce(onPartial: (String) -> Unit): VoiceInputEvent {
        return try {
            withTimeoutOrNull(60.seconds) {
                _events.onSubscription { startListening() }.first { event ->
                    if (event is VoiceInputEvent.PartialResult) onPartial(event.text)
                    event !is VoiceInputEvent.PartialResult
                }
            } ?: VoiceInputEvent.Error(VoiceInputError.NO_MATCH)
        } finally {
            destroy()
        }
    }

    // A null result means the service could not consume the supplied recording.
    internal suspend fun recognizeOpening(pcm: ByteArray): VoiceInputEvent? {
        val source = OpeningSource(pcm)
        return try {
            val descriptor = withContext(Dispatchers.IO) { source.open(applicationContext) }
            coroutineScope {
                val result = async(start = CoroutineStart.UNDISPATCHED) {
                    _events.onSubscription { startListening(descriptor) }.first {
                        it !is VoiceInputEvent.PartialResult
                    }
                }
                try {
                    withTimeoutOrNull(3.seconds) {
                        select<Unit> {
                            source.firstRead.onAwait { }
                            result.onAwait { }
                        }
                    }
                    if (source.firstRead.isCompleted) withTimeoutOrNull(15.seconds) { result.await() }
                    else null
                } finally {
                    result.cancel()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            destroy()
            source.close()
        }
    }

    fun startListening() = startListening(null)

    private fun startListening(source: ParcelFileDescriptor?) {
        if (isRecognizing) {
            return
        }
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.PERMISSION_DENIED))
            return
        }
        if (!isAvailable()) {
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.NOT_AVAILABLE))
            return
        }

        rmsLevel = 0f
        isRecognizing = true
        val speechRecognizer = try {
            val local = offline()
            if (localRecognizer != local) {
                recognizer?.destroy()
                recognizer = null
                localRecognizer = local
            }
            recognizer ?: (if (local) SpeechRecognizer.createOnDeviceSpeechRecognizer(applicationContext)
                else SpeechRecognizer.createSpeechRecognizer(applicationContext)).also { created ->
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
            if (source != null) {
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, source)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SpeechGate.RATE)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, source == null)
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
        try {
            recognizer?.stopListening()
        } catch (_: RuntimeException) {
            isRecognizing = false
            _events.tryEmit(VoiceInputEvent.Error(VoiceInputError.AUDIO))
        }
    }

    fun cancel() {
        if (!isRecognizing) {
            return
        }
        isRecognizing = false
        try {
            recognizer?.cancel()
        } catch (_: RuntimeException) {
            // The recognition service may already have disconnected.
        }
    }

    fun destroy() {
        cancel()
        val current = recognizer
        recognizer = null
        try {
            current?.destroy()
        } catch (_: RuntimeException) {
            // A disconnected service no longer owns this round.
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (isRecognizing) rmsLevel = displayLevel(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() { rmsLevel = 0f }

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
