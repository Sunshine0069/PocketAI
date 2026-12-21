package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class WakeWordPreferences(private val store: DataStore<Preferences>) {
    private val key = booleanPreferencesKey("home_wake_enabled")
    private val suspended = MutableStateFlow(false)

    // If disabling fails on disk, still respect the user's choice for this process.
    val enabled = store.data.map { it[key] == true }
        .catch { if (it is IOException) emit(false) else throw it }
        .combine(suspended) { saved, paused -> saved && !paused }
        .distinctUntilChanged()

    suspend fun setEnabled(enabled: Boolean) {
        if (!enabled) suspended.value = true
        store.edit { it[key] = enabled }
        suspended.value = false
    }
}
