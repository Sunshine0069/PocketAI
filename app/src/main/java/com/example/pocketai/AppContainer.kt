package com.example.pocketai

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.example.pocketai.data.engine.AiEngineProvider
import com.example.pocketai.data.engine.LocalAiEngine
import com.example.pocketai.data.engine.RemoteAiEngine
import com.example.pocketai.data.local.ChatDatabase
import com.example.pocketai.data.model.LocalModelRepositoryImpl
import com.example.pocketai.data.local.secureApiKeyDataStore
import com.example.pocketai.data.local.settingsDataStore
import com.example.pocketai.data.network.CloudApiClient
import com.example.pocketai.data.network.OnlineClient
import com.example.pocketai.data.repository.OnlineRepository
import com.example.pocketai.data.network.QwenSpeechClient
import com.example.pocketai.data.repository.VoiceProfileRepository
import com.example.pocketai.data.repository.WakeWordPreferences
import com.example.pocketai.data.voice.GreetingCache
import com.example.pocketai.data.voice.ReplySpeaker
import com.example.pocketai.data.repository.ChatRepositoryImpl
import com.example.pocketai.data.repository.MemoryRepository
import com.example.pocketai.data.repository.SettingsRepositoryImpl
import com.example.pocketai.data.security.SecureApiKeyStore
import com.example.pocketai.data.voice.TextToSpeechSpeaker
import com.example.pocketai.data.voice.VoiceRecognizer
import com.example.pocketai.data.voice.BackgroundWakeController
import com.example.pocketai.data.voice.WakeWordEngine
import com.example.pocketai.domain.chat.PromptBuilder
import com.example.pocketai.domain.engine.AiEngineAvailability
import com.example.pocketai.domain.repository.ChatRepository
import com.example.pocketai.domain.repository.LocalModelRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.LocalModelSpec
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val applicationContext: Context = context.applicationContext

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val modelDownloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val chatDatabase: ChatDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            ChatDatabase::class.java,
            DATABASE_NAME,
        ).build()
    }

    val settingsRepository: SettingsRepositoryImpl by lazy {
        SettingsRepositoryImpl(
            dataStore = applicationContext.settingsDataStore,
            secureApiKeyStore = SecureApiKeyStore(applicationContext.secureApiKeyDataStore),
        )
    }

    private val localEngineCache = LocalAiEngine.createCache(File(applicationContext.cacheDir, "litert-lm")) {
        runtime.options.value.gpu
    }

    fun releaseLocalEngine() {
        localEngineCache.releaseWhenIdle()
    }

    val localModelRepository: LocalModelRepository get() = runtime

    internal val runtime: LocalModelRepositoryImpl by lazy {
        LocalModelRepositoryImpl(
            context = applicationContext,
            downloadClient = modelDownloadClient,
            engineCache = localEngineCache,
            spec = LocalModelSpec.DEFAULT,
        )
    }

    private val engineProvider: AiEngineProvider by lazy {
        val remoteAiEngine = RemoteAiEngine(
            cloudApiClient = CloudApiClient(okHttpClient),
            settingsRepository = settingsRepository,
        )
        val localAiEngine = LocalAiEngine(
            modelRepository = localModelRepository,
            engineCache = localEngineCache,
        )
        AiEngineProvider(
            engines = mapOf(
                AiEngineType.REMOTE to remoteAiEngine,
                AiEngineType.LOCAL to localAiEngine,
            ),
        )
    }

    val engineAvailability: AiEngineAvailability
        get() = engineProvider

    internal val memoryRepository by lazy {
        MemoryRepository(PreferenceDataStoreFactory.create {
            File(applicationContext.noBackupFilesDir, "memory.preferences_pb")
        })
    }

    internal val onlineRepository by lazy {
        OnlineRepository(
            PreferenceDataStoreFactory.create {
                File(applicationContext.noBackupFilesDir, "online.preferences_pb")
            },
            SecureApiKeyStore(applicationContext.secureApiKeyDataStore, SecureApiKeyStore.Purpose.SEARCH),
            OnlineClient(okHttpClient),
        )
    }

    val chatRepository: ChatRepository by lazy {
        ChatRepositoryImpl(
            chatDao = chatDatabase.chatDao(),
            settingsRepository = settingsRepository,
            engineProvider = engineProvider,
            promptBuilder = PromptBuilder(),
            memories = memoryRepository,
            onlineReply = onlineRepository::reply,
            allowFallback = { runtime.options.value.fallback && runtime.installedModel() != null },
        )
    }

    private fun offlineVoice() = !runtime.ready.value || runtime.options.value.offlineVoice

    fun createVoiceRecognizer(): VoiceRecognizer {
        return VoiceRecognizer(applicationContext, offline = ::offlineVoice)
    }

    internal val appearance by lazy { com.example.pocketai.data.local.AppearanceRepository(applicationContext.settingsDataStore) }
    internal val wakeWordPreferences by lazy { WakeWordPreferences(applicationContext.settingsDataStore) }
    internal val wakeWordEngine by lazy { WakeWordEngine(applicationContext) }
    internal val backgroundWake by lazy { BackgroundWakeController(applicationContext) }

    internal val songBook by lazy {
        com.example.pocketai.data.repository.SongBook(PreferenceDataStoreFactory.create {
            File(applicationContext.noBackupFilesDir, "songs.preferences_pb")
        })
    }

    internal val voiceProfiles by lazy {
        VoiceProfileRepository(
            applicationContext.settingsDataStore,
            SecureApiKeyStore(applicationContext.secureApiKeyDataStore, purpose = SecureApiKeyStore.Purpose.SPEECH),
        )
    }

    internal fun createReplySpeaker() = ReplySpeaker(
        voiceProfiles,
        TextToSpeechSpeaker(applicationContext),
        QwenSpeechClient(okHttpClient),
        GreetingCache(applicationContext.cacheDir),
        offline = ::offlineVoice,
    )

    private companion object {
        const val DATABASE_NAME = "pocketai.db"
    }
}
