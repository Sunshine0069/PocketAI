package com.example.pocketai.viewmodel

import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AppSettings
import com.example.pocketai.model.LocalModelState

data class SettingsUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val baseUrl: String = AppSettings.DEFAULT_BASE_URL,
    val modelName: String = AppSettings.DEFAULT_MODEL_NAME,
    val selectedEngine: AiEngineType = AiEngineType.REMOTE,
    val availableEngines: Set<AiEngineType> = setOf(AiEngineType.REMOTE),
    val autoSpeak: Boolean = false,
    val apiKeyInput: String = "",
    val hasApiKey: Boolean = false,
    val localModelState: LocalModelState = LocalModelState.NotInstalled,
    val localModelOperation: LocalModelOperation? = null,
    val localModelProgress: Float? = null,
    val notice: SettingsNotice? = null,
) {
    val isSelectedEngineAvailable: Boolean
        get() = selectedEngine in availableEngines

    val isLocalModelBusy: Boolean
        get() = localModelOperation != null
}

enum class LocalModelOperation {
    IMPORTING,
    DOWNLOADING,
    DELETING,
}

enum class SettingsNotice(val isError: Boolean) {
    SETTINGS_SAVED(false),
    API_KEY_SAVED(false),
    API_KEY_CLEARED(false),
    LOCAL_MODEL_READY(false),
    LOCAL_MODEL_DELETED(false),
    INVALID_BASE_URL(true),
    API_KEY_REQUIRED(true),
    ENGINE_UNAVAILABLE(true),
    LOCAL_MODEL_SOURCE_UNAVAILABLE(true),
    LOCAL_MODEL_INSUFFICIENT_STORAGE(true),
    LOCAL_MODEL_SIZE_MISMATCH(true),
    LOCAL_MODEL_CHECKSUM_MISMATCH(true),
    LOCAL_MODEL_DOWNLOAD_FAILED(true),
    LOCAL_MODEL_IMPORT_FAILED(true),
    LOCAL_MODEL_DELETE_FAILED(true),
    OPERATION_FAILED(true),
}
