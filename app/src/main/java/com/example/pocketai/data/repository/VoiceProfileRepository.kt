package com.example.pocketai.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.pocketai.data.security.SecureApiKeyStore
import com.example.pocketai.model.VoiceProfile
import kotlinx.coroutines.flow.first

internal class VoiceProfileRepository(
    private val store: DataStore<Preferences>,
    private val keys: SecureApiKeyStore,
) {
    private val selection = stringPreferencesKey("xiaoyue_voice_profile")

    suspend fun selected(): VoiceProfile {
        val name = store.data.first()[selection]
        return VoiceProfile.entries.firstOrNull { it.name == name } ?: VoiceProfile.SOFT
    }

    suspend fun hasKey() = keys.hasApiKey.first()

    suspend fun readKey() = keys.readApiKey()

    suspend fun apply(profile: VoiceProfile, newKey: String) {
        if (profile.isCloud) {
            if (newKey.isNotBlank()) keys.saveApiKey(newKey.trim())
            else require(hasKey())
        }
        store.edit { it[selection] = profile.name }
    }

    suspend fun clearKey() {
        if (selected().isCloud) apply(VoiceProfile.SOFT, "")
        keys.clearApiKey()
    }
}
