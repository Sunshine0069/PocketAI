package com.example.pocketai.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WakeWordPreferencesTest {
    @get:Rule val directory = TemporaryFolder()

    private suspend fun reopen(check: suspend (WakeWordPreferences) -> Unit) {
        val job = SupervisorJob()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            File(directory.root, "settings.preferences_pb")
        }
        try {
            check(WakeWordPreferences(store))
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun disabledByDefaultAndPersistsBothChoices() = runBlocking {
        reopen {
            assertFalse(it.enabled.first())
            it.setEnabled(true)
        }
        reopen {
            assertTrue(it.enabled.first())
            it.setEnabled(false)
        }
        reopen { assertFalse(it.enabled.first()) }
    }
}
