package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.pocketai.model.MemoryField
import com.example.pocketai.model.PersonalMemory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A dedicated store keeps memory edits independent of general settings and chat history. */
class MemoryRepository(private val store: DataStore<Preferences>) {
    private val enabled = booleanPreferencesKey("enabled")
    private val cloud = booleanPreferencesKey("allow_cloud")
    private val fields = MemoryField.entries.associateWith { stringPreferencesKey(it.key) }

    val memory: Flow<PersonalMemory> = store.data.map { data ->
        val active = data[enabled] == true
        PersonalMemory(
            enabled = active,
            allowCloud = active && data[cloud] == true,
            entries = buildMap {
                for ((field, key) in fields) {
                    val value = data[key] ?: continue
                    if (value.isNotBlank() && value.length <= field.limit) put(field, value)
                }
            },
        )
    }

    suspend fun setEnabled(value: Boolean) {
        store.edit {
            it[enabled] = value
            if (!value) it.remove(cloud)
        }
    }

    suspend fun setCloud(value: Boolean) {
        store.edit { it[cloud] = value && it[enabled] == true }
    }

    suspend fun save(field: MemoryField, value: String) {
        val clean = value.trim().replace(Regex("[\\r\\n\\t]+"), " ")
        require(clean.isNotBlank() && clean.length <= field.limit)
        store.edit { it[fields.getValue(field)] = clean }
    }

    suspend fun delete(field: MemoryField) {
        store.edit { it.remove(fields.getValue(field)) }
    }

    suspend fun clear() {
        store.edit { it.clear() }
    }
}
