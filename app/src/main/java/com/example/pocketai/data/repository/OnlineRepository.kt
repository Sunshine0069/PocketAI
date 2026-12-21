package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.example.pocketai.data.network.OnlineClient
import com.example.pocketai.data.network.lookupError
import com.example.pocketai.data.security.SecureApiKeyStore
import com.example.pocketai.domain.tools.OnlineQuery
import com.example.pocketai.domain.tools.SmartLookup
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class OnlineRepository(
    private val preferences: DataStore<Preferences>,
    private val keys: SecureApiKeyStore,
    private val client: OnlineClient,
) {
    private val optIn = booleanPreferencesKey("online_enabled")
    val enabled = preferences.data.map { it[optIn] == true }.catch {
        if (it is IOException) emit(false) else throw it
    }
    val hasKey = keys.hasApiKey

    private val lock = Mutex()
    private val busy = MutableStateFlow(false)
    val lookingUp = busy.asStateFlow()
    private val cache = linkedMapOf<OnlineQuery, Pair<Long, String>>()

    private var version = 0L
    private fun invalidate() = synchronized(cache) {
        version++
        cache.clear()
    }

    suspend fun setEnabled(value: Boolean) {
        preferences.edit { it[optIn] = value }
        if (!value) invalidate()
    }

    suspend fun saveKey(value: String) {
        if (value.isEmpty()) keys.clearApiKey() else keys.saveApiKey(value)
        invalidate()
    }

    suspend fun reply(message: String): String? =
        reply(listOf(ChatMessage("question", ChatRole.USER, message))) { "" }

    suspend fun reply(messages: List<ChatMessage>, model: suspend (List<ChatMessage>) -> String): String? {
        val question = messages.lastOrNull()?.content?.trim() ?: return null
        val direct = SmartLookup.resolve(messages)
        if (direct is OnlineQuery.Hint) return direct.message
        if (!enabled.first()) {
            if (direct == null) return null
            lookupError("联网工具已关闭，请在设置中开启后重试。")
        }
        val query = direct ?: if (hasKey.first()) SmartLookup.decide(question, model) ?: return null else return null
        return lock.withLock {
            if (!enabled.first()) lookupError("联网工具已关闭。")
            val (startVersion, cached) = synchronized(cache) { version to cache[query] }
            val raw = if (cached != null && System.nanoTime() - cached.first < 120_000_000_000L) {
                cached.second
            } else {
                busy.value = true
                try {
                    val result = client.lookup(query, keys::readApiKey)
                    synchronized(cache) {
                        if (version != startVersion) lookupError("联网配置已更改，请重试。")
                        if (cache.size >= 16) cache.remove(cache.keys.first())
                        cache[query] = System.nanoTime() to result
                    }
                    result
                } finally {
                    busy.value = false
                }
            }
            if (query !is OnlineQuery.Search) return@withLock raw
            busy.value = true
            try {
                val answer = SmartLookup.summarize(raw, query, messages.first().id == "voice-style", model)
                if (synchronized(cache) { version != startVersion }) lookupError("联网配置已更改，请重试。")
                answer
            } finally {
                busy.value = false
            }
        }
    }
}
