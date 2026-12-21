package com.example.pocketai.data.local

import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppearanceRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun themeOverridesAreIndependentOfSystem() {
        for (dark in listOf(true, false)) {
            assertEquals(dark, ThemeMode.System.isDark(dark))
            assertTrue(ThemeMode.Dark.isDark(dark))
            assertFalse(ThemeMode.Light.isDark(dark))
        }
    }

    @Test fun changesSurviveReopeningWithoutReplacingOtherPreferences() = runBlocking {
        val file = folder.root.resolve("ui.preferences_pb")
        val other = booleanPreferencesKey("other")
        repeat(2) { attempt ->
            val job = SupervisorJob()
            try {
                val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
                val repository = AppearanceRepository(store)
                if (attempt == 0) {
                    assertEquals(ThemeMode.Light, repository.settings.first().theme)
                    repository.update { it.copy(theme = ThemeMode.System) }
                    assertEquals(ThemeMode.System, repository.settings.first().theme)
                    store.edit {
                        it[stringPreferencesKey("appearance_theme")] = "unknown"
                        it[other] = true
                        it[stringPreferencesKey("appearance_motion")] = "unknown"
                    }
                    assertEquals(Appearance(), repository.settings.first())
                    coroutineScope {
                        launch { repository.update { it.copy(theme = ThemeMode.Dark) } }
                        launch { repository.update { it.copy(motion = MotionMode.Saver) } }
                        launch { repository.update { it.copy(haptics = false) } }
                    }
                }
                assertEquals(Appearance(ThemeMode.Dark, MotionMode.Saver, false), repository.settings.first())
                assertEquals(true, store.data.first()[other])
            } finally {
                job.cancelAndJoin()
            }
        }
    }
}
