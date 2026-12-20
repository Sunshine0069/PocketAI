package com.example.pocketai.data.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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

class LocalModelRepositoryImpl(
    context: Context,
    downloadClient: OkHttpClient,
    override val spec: LocalModelSpec = LocalModelSpec.DEFAULT,
    modelsDir: File = File(context.applicationContext.filesDir, MODELS_DIR_NAME),
) : LocalModelRepository {
    private val applicationContext = context.applicationContext
    private val installer = LocalModelInstaller(modelsDir)
    private val downloader = LocalModelDownloader(downloadClient, installer)
    private val mutex = Mutex()
    private val _state = MutableStateFlow<LocalModelState>(
        installer.snapshot(spec)?.let { LocalModelState.Ready(it) }
            ?: LocalModelState.NotInstalled,
    )
    override val state: StateFlow<LocalModelState> = _state.asStateFlow()

    override suspend fun refresh(): LocalModelState = mutex.withLock {
        val verified = withContext(Dispatchers.IO) {
            installer.verify(spec)
        }
        val newState = if (verified != null) {
            LocalModelState.Ready(verified)
        } else {
            withContext(Dispatchers.IO) {
                installer.delete(spec)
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
        val result = installer.installFromStream(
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
        if (result is LocalModelInstallResult.Success) {
            _state.value = LocalModelState.Ready(result.model)
        }
        result
    }

    override suspend fun downloadModel(
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): LocalModelInstallResult = mutex.withLock {
        val result = downloader.download(spec, onProgress)
        if (result is LocalModelInstallResult.Success) {
            _state.value = LocalModelState.Ready(result.model)
        }
        result
    }

    override suspend fun deleteModel(): Boolean = mutex.withLock {
        val deleted = withContext(Dispatchers.IO) {
            installer.delete(spec)
        }
        if (deleted) {
            _state.value = LocalModelState.NotInstalled
        }
        deleted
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
