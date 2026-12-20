package com.example.pocketai.data.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import androidx.core.content.ContextCompat
import com.example.pocketai.model.AudioIssue
import com.example.pocketai.model.VoiceOutput
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Hold the same recorder across detection and the first utterance, then release it before ASR. */
internal class InterruptionMonitor(private val context: Context) {
    private val recorderLock = Mutex()
    @Volatile private var finishRequested = false

    fun finishOpening() {
        finishRequested = true
    }

    suspend fun awaitRelease() {
        recorderLock.withLock { }
    }

    suspend fun waitForSpeech(
        output: VoiceOutput,
        opening: OpeningBuffer?,
        onTrigger: () -> Boolean,
    ): AudioIssue? = recorderLock.withLock {
        finishRequested = false
        withContext(Dispatchers.IO) {
            val speaker = output == VoiceOutput.SPEAKER
            var recorder: AudioRecord? = null
            var echo: AcousticEchoCanceler? = null
            var suppression: NoiseSuppressor? = null
            try {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED
                ) return@withContext AudioIssue.DETECTION

                val minimum = AudioRecord.getMinBufferSize(
                    SpeechGate.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                )
                if (minimum <= 0) return@withContext AudioIssue.DETECTION
                val input = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    .setAudioFormat(AudioFormat.Builder()
                        .setSampleRate(SpeechGate.RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build())
                    .setBufferSizeInBytes(maxOf(minimum, SpeechGate.FRAME * 8))
                    .build()
                recorder = input
                if (input.state != AudioRecord.STATE_INITIALIZED) return@withContext AudioIssue.DETECTION
                echo = runCatching { AcousticEchoCanceler.create(input.audioSessionId) }.getOrNull()
                val echoEnabled = runCatching {
                    echo?.setEnabled(true)
                    echo?.enabled == true
                }.getOrDefault(false)
                if (speaker && !echoEnabled) return@withContext AudioIssue.ECHO
                suppression = runCatching { NoiseSuppressor.create(input.audioSessionId) }.getOrNull()
                runCatching { suppression?.setEnabled(true) }

                val gate = SpeechGate(speaker)
                val frame = ShortArray(SpeechGate.FRAME)
                var offset = 0
                var triggered = false
                var emptyReads = 0
                currentCoroutineContext().ensureActive()
                input.startRecording()
                if (input.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext AudioIssue.DETECTION
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(frame, offset, frame.size - offset, AudioRecord.READ_NON_BLOCKING)
                    if (count < 0) return@withContext AudioIssue.DETECTION
                    if (count == 0) {
                        if (++emptyReads >= 250) return@withContext AudioIssue.DETECTION
                        delay(8.milliseconds)
                        continue
                    }
                    emptyReads = 0
                    offset += count
                    if (offset == frame.size) {
                        if (triggered) {
                            if (checkNotNull(opening).record(frame) || finishRequested) break
                        } else {
                            opening?.remember(frame)
                            if (gate.accepts(frame)) {
                                if (opening == null) break
                                opening.trigger()
                                if (!withContext(Dispatchers.Main.immediate) { onTrigger() }) {
                                    return@withContext AudioIssue.DETECTION
                                }
                                triggered = true
                            }
                        }
                        offset = 0
                    }
                }
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                AudioIssue.DETECTION
            } finally {
                runCatching { recorder?.stop() }
                runCatching { suppression?.release() }
                runCatching { echo?.release() }
                runCatching { recorder?.release() }
            }
        }
    }
}
