package com.example.pocketai.data.engine

import com.example.pocketai.data.network.CloudApiClient
import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.domain.repository.SettingsRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import kotlinx.coroutines.flow.first

class RemoteAiEngine(
    private val cloudApiClient: CloudApiClient,
    private val settingsRepository: SettingsRepository,
) : AiEngine {
    override val type: AiEngineType = AiEngineType.REMOTE

    override suspend fun generate(messages: List<ChatMessage>): String {
        val settings = settingsRepository.settings.first()
        if (settings.baseUrl.isBlank() || settings.modelName.isBlank()) {
            throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
        }
        val apiKey = settingsRepository.readApiKey()
            ?: throw AiException(AiError(AiErrorKind.MISSING_API_KEY))

        return cloudApiClient.complete(
            baseUrl = settings.baseUrl,
            model = settings.modelName,
            apiKey = apiKey,
            messages = messages,
        )
    }
}
