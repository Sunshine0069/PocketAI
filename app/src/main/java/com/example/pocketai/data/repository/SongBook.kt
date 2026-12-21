package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.example.pocketai.domain.chat.SongRequest
import com.example.pocketai.domain.chat.SungVerse
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

internal data class Library(val tracks: List<SongRequest> = emptyList(), val accompaniment: Boolean = false)

internal object ScoreFile {
    const val example = "月光船\n月光落在小河湾，星星坐上小小船。\n60 62 64 67 69 67 64:2 62 64 67 69 67 62 60:3"

    fun parse(text: String): SongRequest {
        require(text.length <= 2048) { "曲谱过长，请截取短段。" }
        val lines = text.removePrefix("\uFEFF").trim().lines().map { it.trim() }
        require(lines.size == 3) { "请依次填写三行，歌名、歌词、音符。" }
        val (title, lyrics, score) = lines
        require(Regex("""[\u4e00-\u9fffA-Za-z0-9]{1,20}""").matches(title)) { "歌名限 1 到 20 个汉字、字母或数字。" }
        require(SongRequest.builtIns.none { it.title == title }) { "请换一个与内置歌曲不同的歌名。" }
        require(lyrics.length <= 60 && Regex("""[\u4e00-\u9fff，。！？、,!? ]+""").matches(lyrics)) {
            "歌词仅支持中文和常用标点。"
        }
        val notes = score.split(Regex("""[\s,，]+"""))
        require(notes.size in 10..32 && lyrics.count(Char::isLetter) == notes.size) {
            "每个汉字对应一个音符，请填写 10 到 32 个字，标点不计。"
        }
        val pairs = notes.map {
            val parts = it.split(':')
            val pitch = parts.first().toIntOrNull() ?: 0
            val beats = if (parts.size == 1) 1 else parts[1].toIntOrNull() ?: 0
            require(parts.size <= 2 && pitch in 48..84 && beats in 1..4) { "音高范围 48–84，拍数 1–4，例如 60:2。" }
            pitch to beats
        }
        return SongRequest(title, SungVerse(lyrics, pairs.map { it.first }, pairs.map { it.second }))
    }
}

internal class SongBook(private val store: DataStore<Preferences>) {
    private val tracks = stringSetPreferencesKey("songs")
    private val backing = booleanPreferencesKey("backing")
    val library = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { data ->
            val songs = data[tracks].orEmpty().mapNotNull {
                runCatching { ScoreFile.parse(it) }.getOrNull()
            }.sortedBy { it.title }
            Library(songs, data[backing] == true)
        }

    suspend fun add(text: String) {
        val title = ScoreFile.parse(text).title
        store.edit {
            val others = it[tracks].orEmpty().filterNot { old -> ScoreFile.parse(old).title == title }
            require(others.size < 20) { "已达到 20 首上限，请先删除一首。" }
            it[tracks] = others.toSet() + text
        }
    }

    suspend fun remove(title: String) {
        store.edit { it[tracks] = it[tracks].orEmpty().filterNot { old -> ScoreFile.parse(old).title == title }.toSet() }
    }

    suspend fun accompaniment(enabled: Boolean) {
        store.edit { it[backing] = enabled }
    }
}
