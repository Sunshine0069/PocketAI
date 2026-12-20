package com.example.pocketai.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

internal val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
)

internal val Context.secureApiKeyDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "secure_api_key",
)
