package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.pocketai.data.security.SecureApiKeyStore
import com.example.pocketai.domain.repository.SettingsRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AppSettings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine

class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>,
    private val secureApiKeyStore: SecureApiKeyStore,
) : SettingsRepository {
    override val settings: Flow<AppSettings> = combine(
        dataStore.data.catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        },
        secureApiKeyStore.hasApiKey,
    ) { preferences, hasApiKey ->
        AppSettings(
            baseUrl = preferences[BASE_URL_KEY] ?: AppSettings.DEFAULT_BASE_URL,
            modelName = AppSettings.normalizeModelName(
                preferences[MODEL_NAME_KEY] ?: AppSettings.DEFAULT_MODEL_NAME,
            ),
            selectedEngine = preferences[SELECTED_ENGINE_KEY]
                ?.let { stored -> AiEngineType.entries.firstOrNull { it.name == stored } }
                ?: AiEngineType.REMOTE,
            autoSpeak = preferences[AUTO_SPEAK_KEY] ?: false,
            hasApiKey = hasApiKey,
        )
    }

    suspend fun saveChatSpeech(enabled: Boolean) {
        dataStore.edit { it[AUTO_SPEAK_KEY] = enabled }
    }

    override suspend fun saveSettings(
        baseUrl: String,
        modelName: String,
        selectedEngine: AiEngineType,
        autoSpeak: Boolean,
    ) {
        dataStore.edit { preferences ->
            preferences[BASE_URL_KEY] = baseUrl
            preferences[MODEL_NAME_KEY] = AppSettings.normalizeModelName(modelName)
            preferences[SELECTED_ENGINE_KEY] = selectedEngine.name
            preferences[AUTO_SPEAK_KEY] = autoSpeak
        }
    }

    override suspend fun saveApiKey(apiKey: String) {
        secureApiKeyStore.saveApiKey(apiKey)
    }

    override suspend fun readApiKey(): String? {
        return secureApiKeyStore.readApiKey()
    }

    override suspend fun clearApiKey() {
        secureApiKeyStore.clearApiKey()
    }

    private companion object {
        val BASE_URL_KEY = stringPreferencesKey("base_url")
        val MODEL_NAME_KEY = stringPreferencesKey("model_name")
        val SELECTED_ENGINE_KEY = stringPreferencesKey("selected_engine")
        val AUTO_SPEAK_KEY = booleanPreferencesKey("auto_speak")
    }
}
