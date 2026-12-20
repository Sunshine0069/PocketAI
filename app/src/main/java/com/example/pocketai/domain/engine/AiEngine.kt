package com.example.pocketai.domain.engine

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface AiEngine {
    val type: AiEngineType

    fun isAvailable(): Boolean = true

    fun availability(): Flow<Boolean> = flowOf(true)

    suspend fun generate(messages: List<ChatMessage>): String
}
