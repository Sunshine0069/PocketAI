package com.example.pocketai.data.voice

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import java.io.Closeable
import kotlinx.coroutines.CompletableDeferred

/** Read-only descriptor backed by RAM. An ignored EXTRA_AUDIO_SOURCE must not submit a mic result. */
internal class OpeningSource(private val bytes: ByteArray) : ProxyFileDescriptorCallback(), Closeable {
    val firstRead = CompletableDeferred<Unit>()
    private val thread = HandlerThread("voice-opening")
    private var descriptor: ParcelFileDescriptor? = null
    private var closed = false

    fun open(context: Context): ParcelFileDescriptor {
        thread.start()
        val storage = checkNotNull(context.getSystemService(StorageManager::class.java))
        return storage.openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY, this, Handler(thread.looper),
        ).also { descriptor = it }
    }

    override fun onGetSize(): Long = bytes.size.toLong()

    @Synchronized
    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        if (closed || offset !in 0L until bytes.size.toLong()) return 0
        val start = offset.toInt()
        val length = minOf(size, data.size, bytes.size - start)
        bytes.copyInto(data, 0, start, start + length)
        if (start == 0 && length > 0) firstRead.complete(Unit)
        return length
    }

    override fun onRelease() = Unit

    override fun close() {
        synchronized(this) {
            closed = true
            bytes.fill(0)
        }
        runCatching { descriptor?.close() }
        thread.quitSafely()
    }
}
