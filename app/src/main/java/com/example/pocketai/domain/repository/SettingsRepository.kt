package com.example.pocketai.domain.repository

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AppSettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun saveSettings(
        baseUrl: String,
        modelName: String,
        selectedEngine: AiEngineType,
        autoSpeak: Boolean,
    )

    suspend fun saveApiKey(apiKey: String)

    suspend fun readApiKey(): String?

    suspend fun clearApiKey()
}
