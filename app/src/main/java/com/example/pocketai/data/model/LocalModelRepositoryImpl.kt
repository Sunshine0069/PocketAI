package com.example.pocketai.data.model

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.*
import com.example.pocketai.data.local.settingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import android.provider.OpenableColumns
import com.example.pocketai.data.engine.LocalEngineCache
import com.example.pocketai.domain.repository.LocalModelRepository
import com.example.pocketai.model.InstalledLocalModel
import com.example.pocketai.model.LocalModelError
import com.example.pocketai.model.LocalModelInstallResult
import com.example.pocketai.model.LocalModelSpec
import com.example.pocketai.model.LocalModelState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

internal data class RuntimeOptions(
    val model: LocalModelSpec = LocalModelSpec.DEFAULT,
    val gpu: Boolean = false,
    val offlineVoice: Boolean = false,
    val fallback: Boolean = false,
)

internal class LocalModelRepositoryImpl(
    context: Context,
    private val engineCache: LocalEngineCache<*>,
    downloadClient: OkHttpClient,
    spec: LocalModelSpec = LocalModelSpec.DEFAULT,
    modelsDir: File = File(context.applicationContext.filesDir, MODELS_DIR_NAME),
) : LocalModelRepository {
    private val applicationContext = context.applicationContext
    private val installer = LocalModelInstaller(modelsDir)
    private val downloader = LocalModelDownloader(downloadClient, installer)
    private val mutex = Mutex()
    private val _state = MutableStateFlow<LocalModelState>(
        LocalModelState.NotInstalled,
    )
    override val state: StateFlow<LocalModelState> = _state.asStateFlow()

    private val optionsState = MutableStateFlow(RuntimeOptions(model = spec))
    val options = optionsState.asStateFlow()
    override val spec: LocalModelSpec get() = options.value.model
    private val modelKey = stringPreferencesKey("runtime_model")
    private val gpuKey = booleanPreferencesKey("runtime_gpu")
    private val offlineKey = booleanPreferencesKey("runtime_offline_voice")
    private val fallbackKey = booleanPreferencesKey("runtime_fallback")
    private val store = applicationContext.settingsDataStore
    private val readyState = MutableStateFlow(false)
    val ready = readyState.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch(start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock {
                try {
                    val prefs = store.data.first()
                    val model = LocalModelSpec.choices.firstOrNull { it.id == prefs[modelKey] } ?: spec
                    optionsState.value = RuntimeOptions(model, prefs[gpuKey] == true,
                        prefs[offlineKey] == true, prefs[fallbackKey] == true)
                    _state.value = snapshotFor(model)
                } catch (_: java.io.IOException) {
                    optionsState.value = RuntimeOptions(spec, offlineVoice = true)
                } finally {
                    readyState.value = true
                }
            }
        }
    }

    private fun snapshotFor(model: LocalModelSpec): LocalModelState =
        installer.snapshot(model)?.let { LocalModelState.Ready(it) } ?: LocalModelState.NotInstalled

    suspend fun updateOptions(new: RuntimeOptions) = mutex.withLock {
        require(new.model in LocalModelSpec.choices)
        engineCache.changeModel {
            store.edit {
                it[modelKey] = new.model.id
                it[gpuKey] = new.gpu
                it[offlineKey] = new.offlineVoice
                it[fallbackKey] = new.fallback
            }
            _state.value = snapshotFor(new.model)
            optionsState.value = new
        }
    }

    override suspend fun refresh(): LocalModelState = mutex.withLock {
        val verified = withContext(Dispatchers.IO) {
            installer.verify(spec)
        }
        val newState = if (verified != null) {
            LocalModelState.Ready(verified)
        } else {
            engineCache.changeModel {
                installer.delete(spec)
                _state.value = LocalModelState.NotInstalled
            }
            LocalModelState.NotInstalled
        }
        _state.value = newState
        newState
    }

    override suspend fun importModel(
        sourceUri: String,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit,
    ): LocalModelInstallResult = mutex.withLock {
        val uri = try {
            Uri.parse(sourceUri)
        } catch (_: Exception) {
            return@withLock LocalModelInstallResult.Failure(LocalModelError.SOURCE_UNAVAILABLE)
        }
        val totalBytes = withContext(Dispatchers.IO) {
            queryContentSize(uri)
        }
        install {
            installer.installFromStream(
                spec = spec,
                openSource = {
                    try {
                        applicationContext.contentResolver.openInputStream(uri)
                    } catch (_: Exception) {
                        null
                    }
                },
                totalBytes = totalBytes,
                onProgress = onProgress,
            )
        }
    }

    override suspend fun downloadModel(
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): LocalModelInstallResult = mutex.withLock {
        install { downloader.download(spec, onProgress) }
    }

    private suspend fun install(
        operation: suspend () -> LocalModelInstallResult,
    ): LocalModelInstallResult = engineCache.changeModel {
        val result = operation()
        if (result is LocalModelInstallResult.Success) {
            _state.value = LocalModelState.Ready(result.model)
        }
        result
    }

    override suspend fun deleteModel(): Boolean = mutex.withLock {
        engineCache.changeModel {
            val deleted = installer.delete(spec)
            if (deleted) {
                _state.value = LocalModelState.NotInstalled
            }
            deleted
        }
    }

    override fun installedModel(): InstalledLocalModel? {
        return (state.value as? LocalModelState.Ready)?.model
    }

    private fun queryContentSize(uri: Uri): Long? {
        return try {
            applicationContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    return@use null
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    cursor.getLong(sizeIndex)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val MODELS_DIR_NAME = "models"
    }
}
