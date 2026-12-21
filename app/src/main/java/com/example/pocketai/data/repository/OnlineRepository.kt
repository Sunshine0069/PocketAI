package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.example.pocketai.data.network.OnlineClient
import com.example.pocketai.data.network.lookupError
import com.example.pocketai.data.security.SecureApiKeyStore
import com.example.pocketai.domain.tools.OnlineQuery
import com.example.pocketai.domain.tools.OnlineRouter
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

    suspend fun setEnabled(value: Boolean) {
        preferences.edit { it[optIn] = value }
    }

    suspend fun saveKey(value: String) {
        if (value.isEmpty()) keys.clearApiKey() else keys.saveApiKey(value)
    }

    suspend fun reply(message: String): String? {
        val query = OnlineRouter.parse(message) ?: return null
        if (query is OnlineQuery.Hint) return query.message
        if (!enabled.first()) lookupError("联网工具已关闭，请在设置中开启后重试。")
        return client.lookup(query, keys::readApiKey)
    }
}
