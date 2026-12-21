package com.example.pocketai.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.data.repository.Library
import com.example.pocketai.data.repository.ScoreFile
import com.example.pocketai.data.voice.SongCache
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal class SongBookViewModel(app: Application) : AndroidViewModel(app) {
    private val book = (app as PocketAiApplication).container.songBook
    val library = book.library.stateIn(viewModelScope, SharingStarted.Eagerly, Library())
    val draft = MutableStateFlow("")
    val notice = MutableStateFlow("")
    val busy = MutableStateFlow(false)

    fun read(uri: Uri) = run {
        val resolver = getApplication<Application>().contentResolver
        val bytes = resolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(8193)
            var offset = 0
            while (offset < buffer.size) {
                val count = stream.read(buffer, offset, buffer.size - offset)
                if (count <= 0) break
                offset += count
            }
            require(offset < buffer.size) { "请选择 8 KB 以内的 UTF-8 文本。" }
            buffer.copyOf(offset)
        } ?: error("unreadable")
        draft.value = bytes.toString(Charsets.UTF_8)
        "请核对内容，再保存到曲库。"
    }

    fun save() = run {
        val text = draft.value
        val title = ScoreFile.parse(text).title
        book.add(text)
        draft.value = ""
        "已保存，试试说“唱$title”。"
    }

    fun delete(title: String) = run {
        book.remove(title)
        SongCache.clear(getApplication<Application>().cacheDir)
        "已删除歌曲并清空试唱缓存。"
    }

    fun clear() = run {
        SongCache.clear(getApplication<Application>().cacheDir)
        "已清空试唱缓存。"
    }

    fun toggle(value: Boolean) = run {
        book.accompaniment(value)
        ""
    }

    private fun run(action: suspend () -> String) {
        if (!busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                notice.value = withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (invalid: IllegalArgumentException) {
                notice.value = invalid.message ?: "请检查曲谱格式。"
            } catch (_: Exception) {
                notice.value = "操作失败，请检查文件或存储空间。"
            } finally {
                busy.value = false
            }
        }
    }
}
