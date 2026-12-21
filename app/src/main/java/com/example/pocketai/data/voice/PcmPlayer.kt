package com.example.pocketai.data.voice

import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Qwen returns 24 kHz mono PCM16. Wait for the output head, not just the last write. */
internal object PcmPlayer {
    suspend fun play(
        audio: Flow<ByteArray>,
        conversation: Boolean,
        onStart: () -> Unit,
        sampleRate: Int = 24_000,
        onLevel: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        val minimum = AudioTrack.getMinBufferSize(sampleRate, format.channelMask, format.encoding)
        check(minimum > 0)
        val track = AudioTrack.Builder()
            .setAudioAttributes(speechAttributes(conversation))
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, sampleRate / 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        var meter: Job? = null
        try {
            val envelope = if (conversation) SpeechEnvelope(track.bufferSizeInFrames) else null
            // One track per reply keeps the output head monotonic across sentence boundaries.
            track.setStartThresholdInFrames(1)
            var frames = 0L
            audio.collect { bytes ->
                require(bytes.isNotEmpty() && bytes.size % 2 == 0)
                if (frames == 0L) {
                    track.play()
                    // The meter belongs to the whole track, outside any individual write timeout.
                    if (envelope != null) meter = launch {
                        while (isActive) {
                            val level = envelope.levelAt(track.playbackHeadPosition.toLong())
                            withContext(Dispatchers.Main.immediate) { onLevel(level) }
                            delay(32.milliseconds)
                        }
                    }
                }
                val written = withTimeoutOrNull((bytes.size * 500L / sampleRate + 10_000L).milliseconds) {
                    var offset = 0
                    while (offset < bytes.size) {
                        currentCoroutineContext().ensureActive()
                        val count = track.write(
                            bytes, offset, minOf(8192, bytes.size - offset), AudioTrack.WRITE_NON_BLOCKING,
                        )
                        check(count >= 0)
                        if (count == 0) {
                            delay(10.milliseconds)
                            continue
                        }
                        envelope?.append(bytes, offset, count)
                        if (frames == 0L && offset == 0) {
                            withContext(Dispatchers.Main.immediate) { onStart() }
                        }
                        offset += count
                    }
                    true
                }
                check(written == true)
                frames += bytes.size / 2
            }
            if (frames > 0) {
                val drained = withTimeoutOrNull(10_000.milliseconds) {
                    while (track.playbackHeadPosition.toLong() < frames) delay(20.milliseconds)
                    true
                }
                check(drained == true)
            }
        } finally {
            try {
                // Finish all head reads before the native track can be released.
                withContext(NonCancellable) { meter?.cancelAndJoin() }
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                track.flush()
            } finally {
                track.release()
            }
        }
    }
}
