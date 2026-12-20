package com.example.pocketai.data.engine

import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.domain.engine.AiEngineAvailability
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class AiEngineProvider(
    private val engines: Map<AiEngineType, AiEngine>,
) : AiEngineAvailability {
    override val availableEngines: Flow<Set<AiEngineType>> =
        if (engines.isEmpty()) {
            flowOf(emptySet())
        } else {
            val availabilityFlows = engines.map { (type, engine) ->
                engine.availability().map { available -> type to available }
            }
            combine(availabilityFlows) { availability ->
                availability
                    .filter { it.second }
                    .map { it.first }
                    .toSet()
            }
        }

    fun getEngine(type: AiEngineType): AiEngine {
        return engines[type]
            ?: throw AiException(AiError(AiErrorKind.ENGINE_UNAVAILABLE))
    }

    override fun isAvailable(type: AiEngineType): Boolean {
        return engines[type]?.isAvailable() == true
    }
}
