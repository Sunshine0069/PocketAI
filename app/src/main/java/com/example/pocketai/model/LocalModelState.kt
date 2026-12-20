package com.example.pocketai.model

data class InstalledLocalModel(
    val spec: LocalModelSpec,
    val filePath: String,
    val sizeBytes: Long,
)

sealed interface LocalModelState {
    data object NotInstalled : LocalModelState

    data class Ready(val model: InstalledLocalModel) : LocalModelState
}

enum class LocalModelError {
    SOURCE_UNAVAILABLE,
    INSUFFICIENT_STORAGE,
    SIZE_MISMATCH,
    CHECKSUM_MISMATCH,
    DOWNLOAD_FAILED,
    IO_ERROR,
}

sealed interface LocalModelInstallResult {
    data class Success(val model: InstalledLocalModel) : LocalModelInstallResult

    data class Failure(
        val error: LocalModelError,
        val detail: String? = null,
    ) : LocalModelInstallResult
}
