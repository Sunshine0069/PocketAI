package com.example.pocketai.data.voice

import com.example.pocketai.domain.chat.SungVerse
import java.io.*
import java.security.MessageDigest
import java.util.zip.CRC32

/** Cache only the processed dry vocal. All file access runs on the IO dispatcher. */
internal object SongCache {
    private const val LIMIT = 16L * 1024 * 1024

    fun key(verse: SungVerse, voice: String): String {
        val data = "v1|$voice|${verse.lyrics}|${verse.midi}|${verse.beats}"
        return MessageDigest.getInstance("SHA-256").digest(data.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    @Synchronized fun read(dir: File, key: String): GreetingClip? {
        val file = File(dir, "songs/$key.pcm")
        return try {
            DataInputStream(file.inputStream().buffered()).use {
                val rate = it.readInt()
                val size = it.readInt()
                if (rate !in 8000..48000 || size !in 2..8000000 || size % 2 != 0) return null
                val data = ByteArray(size)
                it.readFully(data)
                if (it.readLong() != CRC32().apply { update(data) }.value || it.read() != -1) return null
                file.setLastModified(System.currentTimeMillis())
                GreetingClip(rate, data)
            }
        } catch (_: IOException) { null }
    }

    @Synchronized fun save(dir: File, key: String, clip: GreetingClip) {
        val root = File(dir, "songs")
        try {
            if (!root.isDirectory && !root.mkdirs()) return
            val tmp = File.createTempFile("song", ".tmp", root)
            try {
                DataOutputStream(tmp.outputStream().buffered()).use {
                    it.writeInt(clip.rate)
                    it.writeInt(clip.pcm.size)
                    it.write(clip.pcm)
                    it.writeLong(CRC32().apply { update(clip.pcm) }.value)
                }
                tmp.renameTo(File(root, "$key.pcm"))
            } finally { tmp.delete() }
            var total = 0L
            root.listFiles()?.sortedByDescending { it.lastModified() }?.forEach {
                total += it.length()
                if (total > LIMIT) it.delete()
            }
        } catch (_: IOException) {
            // Low storage must not prevent playback.
        }
    }

    @Synchronized fun clear(dir: File) {
        File(dir, "songs").listFiles()?.forEach { if (it.isFile) it.delete() }
    }
}
