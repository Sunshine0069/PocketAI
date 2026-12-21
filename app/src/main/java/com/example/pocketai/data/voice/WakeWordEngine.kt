package com.example.pocketai.data.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class WakeWordEngine(private val context: Context) {
    private val exclusive = Mutex()

    suspend fun awaitRelease() = exclusive.withLock { }

    suspend fun listen(timeoutMillis: Long = 15_000L, onReady: () -> Unit): WakeResult = exclusive.withLock {
        withContext(Dispatchers.IO) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) return@withContext WakeResult.PERMISSION

            try {
                WakeWordDetector(context.assets).use { detector ->
                    currentCoroutineContext().ensureActive()
                    record(detector, timeoutMillis, onReady)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                WakeResult.PERMISSION
            } catch (_: LinkageError) {
                WakeResult.MODEL_ERROR
            } catch (_: Exception) {
                WakeResult.MODEL_ERROR
            }
        }
    }

    private suspend fun record(detector: WakeWordDetector, timeoutMillis: Long, onReady: () -> Unit): WakeResult {
        val rate = WakeWordDetector.RATE
        val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) return WakeResult.AUDIO_ERROR
        var recorder: AudioRecord? = null
        try {
            val mic = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build())
                .setBufferSizeInBytes(maxOf(minimum, rate / 2))
                .build()
            recorder = mic
            if (mic.state != AudioRecord.STATE_INITIALIZED) return WakeResult.AUDIO_ERROR
            currentCoroutineContext().ensureActive()
            mic.startRecording()
            if (mic.recordingState != AudioRecord.RECORDSTATE_RECORDING) return WakeResult.AUDIO_ERROR
            withContext(Dispatchers.Main.immediate) { onReady() }
            return detectWakeWord(
                read = { data, offset, size -> mic.read(data, offset, size, AudioRecord.READ_NON_BLOCKING) },
                accept = detector::accept,
                timeoutMillis = timeoutMillis,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SecurityException) {
            return WakeResult.PERMISSION
        } catch (_: IllegalStateException) {
            return WakeResult.AUDIO_ERROR
        } catch (_: IllegalArgumentException) {
            return WakeResult.AUDIO_ERROR
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }
}
