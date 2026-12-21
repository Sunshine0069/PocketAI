package com.example.pocketai.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class SecureApiKeyStore(
    private val dataStore: DataStore<Preferences>,
    purpose: Purpose = Purpose.CHAT,
) {
    enum class Purpose(val prefix: String) { CHAT("api"), SPEECH("speech"), SEARCH("search") }

    // Existing chat and speech aliases must remain stable across updates.
    private val alias = "pocketai_${purpose.prefix}_key"
    private val ciphertextKey = stringPreferencesKey("${purpose.prefix}_key_ciphertext")
    private val ivKey = stringPreferencesKey("${purpose.prefix}_key_iv")

    val hasApiKey: Flow<Boolean> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences ->
            val hasCiphertext = preferences[ciphertextKey] != null
            val hasIv = preferences[ivKey] != null
            hasCiphertext && hasIv
        }

    suspend fun saveApiKey(apiKey: String) {
        require(apiKey.isNotBlank()) { "API key must not be blank." }
        val (ciphertext, iv) = withContext(Dispatchers.IO) {
            encrypt(apiKey)
        }
        dataStore.edit { preferences ->
            preferences[ciphertextKey] = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            preferences[ivKey] = Base64.encodeToString(iv, Base64.NO_WRAP)
        }
    }

    suspend fun readApiKey(): String? {
        val preferences = dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .first()
        val ciphertext = preferences[ciphertextKey] ?: return null
        val iv = preferences[ivKey] ?: return null

        return try {
            withContext(Dispatchers.IO) {
                val decodedCiphertext = Base64.decode(ciphertext, Base64.NO_WRAP)
                val decodedIv = Base64.decode(iv, Base64.NO_WRAP)
                decrypt(decodedCiphertext, decodedIv)
            }
        } catch (_: GeneralSecurityException) {
            clearApiKey()
            null
        } catch (_: IllegalArgumentException) {
            clearApiKey()
            null
        }
    }

    suspend fun clearApiKey() {
        dataStore.edit { preferences ->
            preferences.remove(ciphertextKey)
            preferences.remove(ivKey)
        }
    }

    private fun encrypt(plainText: String): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return ciphertext to cipher.iv
    }

    private fun decrypt(ciphertext: ByteArray, iv: ByteArray): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getExistingSecretKey(),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv),
        )
        val plainText = cipher.doFinal(ciphertext)
        return String(plainText, Charsets.UTF_8)
    }

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = loadKeyStore()
        val existingKey = keyStore.getKey(alias, null) as? SecretKey
        existingKey?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEY_STORE,
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun getExistingSecretKey(): SecretKey {
        val existingKey = loadKeyStore().getKey(alias, null) as? SecretKey
        return existingKey
            ?: throw GeneralSecurityException("API key encryption key is missing.")
    }

    private fun loadKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEY_STORE).apply {
            load(null)
        }
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_LENGTH_BITS = 128
    }
}
