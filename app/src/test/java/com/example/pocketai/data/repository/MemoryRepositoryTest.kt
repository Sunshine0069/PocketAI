package com.example.pocketai.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.pocketai.model.MemoryField
import com.example.pocketai.model.PersonalMemory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal suspend fun withMemoryFile(file: File, block: suspend (MemoryRepository) -> Unit) {
    val job = SupervisorJob()
    val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
    try {
        block(MemoryRepository(store))
    } finally {
        job.cancelAndJoin()
    }
}

class MemoryRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun survivesReopeningAndRevokesCloudWhenSwitchedOff() = runBlocking {
        val file = File(folder.root, "memory.preferences_pb")
        withMemoryFile(file) { repo ->
            assertEquals(PersonalMemory(), repo.memory.first())
            repo.setCloud(true)
            repo.setEnabled(true)
            assertFalse(repo.memory.first().allowCloud)
            repo.save(MemoryField.INTERESTS, "  摄影\n骑行  ")
            repo.setCloud(true)
        }
        withMemoryFile(file) { repo ->
            val saved = repo.memory.first()
            assertTrue(saved.enabled && saved.allowCloud)
            assertEquals("摄影 骑行", saved.entries[MemoryField.INTERESTS])
            repo.setEnabled(false)
            repo.setEnabled(true)
            assertFalse(repo.memory.first().allowCloud)
            assertEquals(saved.entries, repo.memory.first().entries)
        }
    }

    @Test
    fun editDeleteAndClearAffectOnlyIntendedValues() = runBlocking {
        withMemoryFile(File(folder.root, "memory.preferences_pb")) { repo ->
            repo.setEnabled(true)
            repo.setCloud(true)
            repo.save(MemoryField.NAME, "林嘉")
            repo.save(MemoryField.NICKNAME, "阿嘉")
            repo.save(MemoryField.NICKNAME, "小林")
            assertEquals("小林", repo.memory.first().entries[MemoryField.NICKNAME])
            repo.delete(MemoryField.NAME)
            assertEquals(mapOf(MemoryField.NICKNAME to "小林"), repo.memory.first().entries)
            repo.clear()
            assertEquals(PersonalMemory(), repo.memory.first())
        }
    }

    @Test
    fun invalidEditCannotReplaceAnExistingValue() = runBlocking {
        withMemoryFile(File(folder.root, "memory.preferences_pb")) { repo ->
            repo.save(MemoryField.NAME, "小林")
            for (bad in listOf("  ", "长".repeat(25))) {
                val failure = runCatching { repo.save(MemoryField.NAME, bad) }.exceptionOrNull()
                assertTrue(failure is IllegalArgumentException)
            }
            assertEquals("小林", repo.memory.first().entries[MemoryField.NAME])
        }
    }
}
