package com.example.pocketai.domain.repository

import com.example.pocketai.model.InstalledLocalModel
import com.example.pocketai.model.LocalModelInstallResult
import com.example.pocketai.model.LocalModelSpec
import com.example.pocketai.model.LocalModelState
import kotlinx.coroutines.flow.StateFlow

interface LocalModelRepository {
    val spec: LocalModelSpec

    val state: StateFlow<LocalModelState>

    suspend fun refresh(): LocalModelState

    suspend fun importModel(
        sourceUri: String,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): LocalModelInstallResult

    suspend fun downloadModel(
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): LocalModelInstallResult

    suspend fun deleteModel(): Boolean

    fun installedModel(): InstalledLocalModel?
}
