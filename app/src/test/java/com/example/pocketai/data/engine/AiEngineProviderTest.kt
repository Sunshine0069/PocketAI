package com.example.pocketai.data.engine

import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEngineProviderTest {
    private val remoteEngine = FakeEngine(AiEngineType.REMOTE)
    private val localEngine = FakeEngine(
        type = AiEngineType.LOCAL,
        initiallyAvailable = false,
    )
    private val remoteOnlyProvider = AiEngineProvider(
        engines = mapOf(
            AiEngineType.REMOTE to remoteEngine,
        ),
    )
    private val dualProvider = AiEngineProvider(
        engines = mapOf(
            AiEngineType.REMOTE to remoteEngine,
            AiEngineType.LOCAL to localEngine,
        ),
    )

    @Test
    fun isAvailable_returnsTrueForRegisteredEngine() {
        assertTrue(remoteOnlyProvider.isAvailable(AiEngineType.REMOTE))
    }

    @Test
    fun isAvailable_returnsFalseForUnregisteredEngine() {
        assertFalse(remoteOnlyProvider.isAvailable(AiEngineType.LOCAL))
    }

    @Test
    fun getEngine_throwsEngineUnavailableForUnregisteredEngine() {
        val exception = try {
            remoteOnlyProvider.getEngine(AiEngineType.LOCAL)
            null
        } catch (error: AiException) {
            error
        }

        assertEquals(AiErrorKind.ENGINE_UNAVAILABLE, exception?.error?.kind)
    }

    @Test
    fun availableEngines_updatesWhenEngineAvailabilityChanges() = runBlocking {
        assertEquals(setOf(AiEngineType.REMOTE), dualProvider.availableEngines.first())
        assertFalse(dualProvider.isAvailable(AiEngineType.LOCAL))

        localEngine.available = true

        assertTrue(dualProvider.isAvailable(AiEngineType.LOCAL))
        assertEquals(
            setOf(AiEngineType.REMOTE, AiEngineType.LOCAL),
            dualProvider.availableEngines.first(),
        )

        localEngine.available = false

        assertEquals(setOf(AiEngineType.REMOTE), dualProvider.availableEngines.first())
    }

    private class FakeEngine(
        override val type: AiEngineType,
        initiallyAvailable: Boolean = true,
    ) : AiEngine {
        private val availableState = MutableStateFlow(initiallyAvailable)

        var available: Boolean
            get() = availableState.value
            set(value) {
                availableState.value = value
            }

        override fun isAvailable(): Boolean = availableState.value

        override fun availability(): Flow<Boolean> = availableState

        override suspend fun generate(messages: List<ChatMessage>): String = "reply"
    }
}
