package com.example.pocketai.domain.engine

import com.example.pocketai.model.AiEngineType
import kotlinx.coroutines.flow.Flow

interface AiEngineAvailability {
    val availableEngines: Flow<Set<AiEngineType>>

    fun isAvailable(type: AiEngineType): Boolean
}
