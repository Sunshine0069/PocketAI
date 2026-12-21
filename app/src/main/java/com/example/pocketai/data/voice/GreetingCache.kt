package com.example.pocketai.data.voice

import com.example.pocketai.model.VoiceProfile
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Keep a single intonation contour. Only the spoken brand gets a light pause.
internal fun spokenGreeting(text: String): String =
    if (text.startsWith("华人牌，")) text.replaceFirst("华人牌，", "华人牌、") else text

internal data class GreetingClip(val rate: Int, val pcm: ByteArray)

private fun valid(rate: Int, size: Int) =
    rate in 8000..48000 && size % 2 == 0 && size in rate * 4..rate * 40

/** Bounded PCM collector for a fixed greeting or one short sung verse. */
internal class GreetingRecording {
    private val bytes = ByteArrayOutputStream()
    private var rate = 0

    @Synchronized
    fun begin(sampleRate: Int) {
        bytes.reset()
        rate = sampleRate.takeIf { it in 8000..48000 } ?: 0
    }

    @Synchronized
    fun append(chunk: ByteArray) {
        if (bytes.size() + chunk.size > rate * 40) rate = 0
        if (rate != 0) bytes.write(chunk)
    }

    @Synchronized
    fun verse(): GreetingClip? =
        if (rate > 0 && bytes.size() % 2 == 0 && bytes.size() in rate..rate * 40)
            GreetingClip(rate, bytes.toByteArray()) else null

    @Synchronized
    fun complete(): GreetingClip? =
        if (valid(rate, bytes.size())) GreetingClip(rate, bytes.toByteArray()) else null
}

internal class GreetingCache(private val directory: File) {
    private fun path(profile: VoiceProfile) = File(directory, "greeting-v1-${profile.name}.pcm")

    suspend fun read(profile: VoiceProfile, text: String): GreetingClip? = withContext(Dispatchers.IO) {
        try {
            DataInputStream(path(profile).inputStream().buffered()).use { input ->
                if (input.readUTF() != text) return@use null
                val rate = input.readInt()
                val size = input.readInt()
                if (!valid(rate, size)) return@use null
                val data = ByteArray(size)
                input.readFully(data)
                if (input.readLong() != checksum(data) || input.read() != -1) return@use null
                GreetingClip(rate, data)
            }
        } catch (_: IOException) {
            null
        }
    }

    suspend fun save(profile: VoiceProfile, text: String, recording: GreetingRecording) = withContext(Dispatchers.IO) {
        val clip = recording.complete() ?: return@withContext
        try {
            val temp = File.createTempFile("greeting", ".tmp", directory)
            try {
                DataOutputStream(temp.outputStream().buffered()).use {
                    it.writeUTF(text)
                    it.writeInt(clip.rate)
                    it.writeInt(clip.pcm.size)
                    it.write(clip.pcm)
                    it.writeLong(checksum(clip.pcm))
                }
                Files.move(temp.toPath(), path(profile).toPath(), StandardCopyOption.ATOMIC_MOVE)
            } finally {
                temp.delete()
            }
        } catch (_: IOException) {
            // A full cache must not turn successful playback into a failed conversation.
        }
    }

    private fun checksum(bytes: ByteArray) = CRC32().apply { update(bytes) }.value
}
