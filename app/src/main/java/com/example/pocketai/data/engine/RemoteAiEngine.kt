package com.example.pocketai.data.engine

import com.example.pocketai.data.network.CloudApiClient
import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.domain.repository.SettingsRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.AppSettings
import com.example.pocketai.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

class RemoteAiEngine(
    private val cloudApiClient: CloudApiClient,
    private val settingsRepository: SettingsRepository,
) : AiEngine {
    override val type: AiEngineType = AiEngineType.REMOTE

    override suspend fun generate(messages: List<ChatMessage>): String =
        withCredentials { settings, key ->
            cloudApiClient.complete(settings.baseUrl, settings.modelName, key, messages)
        }

    override fun stream(messages: List<ChatMessage>): Flow<String> = flow {
        withCredentials { settings, key ->
            emitAll(cloudApiClient.stream(settings.baseUrl, settings.modelName, key, messages))
        }
    }

    private suspend fun <T> withCredentials(block: suspend (AppSettings, String) -> T): T {
        val settings = settingsRepository.settings.first()
        if (settings.baseUrl.isBlank() || settings.modelName.isBlank()) {
            throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
        }
        val apiKey = settingsRepository.readApiKey()
            ?: throw AiException(AiError(AiErrorKind.MISSING_API_KEY))

        return block(settings, apiKey)
    }
}
