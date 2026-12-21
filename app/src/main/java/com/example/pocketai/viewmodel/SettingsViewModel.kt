package com.example.pocketai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AppSettings
import com.example.pocketai.model.LocalModelError
import com.example.pocketai.model.LocalModelInstallResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as PocketAiApplication).container
    private val settingsRepository = container.settingsRepository
    private val engineAvailability = container.engineAvailability
    private val localModelRepository = container.localModelRepository
    private var localModelJob: Job? = null
    internal val runtimeOptions = container.runtime.options
    internal val runtimeReady = container.runtime.ready
    internal val updatingRuntime = MutableStateFlow(false)

    internal fun configureRuntime(options: com.example.pocketai.data.model.RuntimeOptions) {
        if (uiState.value.isLocalModelBusy || !updatingRuntime.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                container.runtime.updateOptions(options)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(notice = SettingsNotice.OPERATION_FAILED) }
            } finally {
                updatingRuntime.value = false
            }
        }
    }
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        observeEngineAvailability()
        observeLocalModelState()
        refreshLocalModel()
        loadSettings()
    }

    private fun observeEngineAvailability() {
        viewModelScope.launch {
            engineAvailability.availableEngines.collect { engines ->
                _uiState.update { it.copy(availableEngines = engines) }
            }
        }
    }

    private fun observeLocalModelState() {
        viewModelScope.launch {
            localModelRepository.state.collect { modelState ->
                _uiState.update { it.copy(localModelState = modelState) }
            }
        }
    }

    private fun refreshLocalModel() {
        viewModelScope.launch {
            try {
                localModelRepository.refresh()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep the current snapshot when verification cannot run.
            }
        }
    }

    private fun loadSettings() {
        viewModelScope.launch {
            try {
                val settings = settingsRepository.settings.first()
                val availableEngines = loadAvailableEngines()
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        baseUrl = settings.baseUrl,
                        modelName = AppSettings.normalizeModelName(settings.modelName),
                        selectedEngine = settings.selectedEngine,
                        availableEngines = availableEngines,
                        autoSpeak = settings.autoSpeak,
                        hasApiKey = settings.hasApiKey,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        notice = SettingsNotice.OPERATION_FAILED,
                    )
                }
            }
        }
    }

    fun onBaseUrlChange(value: String) {
        _uiState.update { it.copy(baseUrl = value, notice = null) }
    }

    fun onModelNameChange(value: String) {
        if (value !in AppSettings.SUPPORTED_MODEL_NAMES) {
            return
        }
        _uiState.update { it.copy(modelName = value, notice = null) }
    }

    fun onEngineChange(engine: AiEngineType) {
        if (!engineAvailability.isAvailable(engine)) {
            return
        }
        _uiState.update { it.copy(selectedEngine = engine, notice = null) }
    }

    fun onAutoSpeakChange(enabled: Boolean) {
        val before = _uiState.value
        if (before.isSaving || before.isLoading || before.autoSpeak == enabled) return
        _uiState.update { it.copy(autoSpeak = enabled, isSaving = true, notice = null) }
        viewModelScope.launch {
            try {
                settingsRepository.saveChatSpeech(enabled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(autoSpeak = before.autoSpeak, notice = SettingsNotice.OPERATION_FAILED) }
            } finally {
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun onApiKeyChange(value: String) {
        _uiState.update { it.copy(apiKeyInput = value, notice = null) }
    }

    fun saveGeneralSettings() {
        val state = _uiState.value
        val baseUrl = state.baseUrl.trim()
        val modelName = AppSettings.normalizeModelName(state.modelName)
        val validationNotice = when {
            !state.isSelectedEngineAvailable -> SettingsNotice.ENGINE_UNAVAILABLE
            !isValidHttpsBaseUrl(baseUrl) -> SettingsNotice.INVALID_BASE_URL
            else -> null
        }
        if (validationNotice != null) {
            _uiState.update { it.copy(notice = validationNotice) }
            return
        }

        val normalizedBaseUrl = baseUrl.trimEnd('/')
        launchOperation(
            successNotice = SettingsNotice.SETTINGS_SAVED,
            transform = {
                it.copy(
                    baseUrl = normalizedBaseUrl,
                    modelName = modelName,
                )
            },
        ) {
            settingsRepository.saveSettings(
                baseUrl = normalizedBaseUrl,
                modelName = modelName,
                selectedEngine = state.selectedEngine,
                autoSpeak = state.autoSpeak,
            )
        }
    }

    fun saveApiKey() {
        val apiKey = _uiState.value.apiKeyInput.trim()
        if (apiKey.isEmpty()) {
            _uiState.update { it.copy(notice = SettingsNotice.API_KEY_REQUIRED) }
            return
        }

        launchOperation(
            successNotice = SettingsNotice.API_KEY_SAVED,
            transform = {
                it.copy(
                    apiKeyInput = "",
                    hasApiKey = true,
                )
            },
        ) {
            settingsRepository.saveApiKey(apiKey)
        }
    }

    fun clearApiKey() {
        launchOperation(
            successNotice = SettingsNotice.API_KEY_CLEARED,
            transform = {
                it.copy(
                    apiKeyInput = "",
                    hasApiKey = false,
                )
            },
        ) {
            settingsRepository.clearApiKey()
        }
    }

    fun importLocalModel(sourceUri: String) {
        startLocalModelInstall(operation = LocalModelOperation.IMPORTING) { onProgress ->
            localModelRepository.importModel(sourceUri, onProgress)
        }
    }

    fun downloadLocalModel() {
        startLocalModelInstall(operation = LocalModelOperation.DOWNLOADING) { onProgress ->
            localModelRepository.downloadModel(onProgress)
        }
    }

    fun cancelLocalModelOperation() {
        if (_uiState.value.localModelOperation == LocalModelOperation.DELETING) {
            return
        }
        localModelJob?.cancel()
        _uiState.update {
            it.copy(
                localModelOperation = null,
                localModelProgress = null,
            )
        }
    }

    fun deleteLocalModel() {
        if (_uiState.value.isLocalModelBusy) {
            return
        }
        val job = viewModelScope.launch {
            val thisJob = coroutineContext[Job]
            _uiState.update {
                it.copy(
                    localModelOperation = LocalModelOperation.DELETING,
                    localModelProgress = null,
                    notice = null,
                )
            }
            try {
                val deleted = localModelRepository.deleteModel()
                _uiState.update {
                    it.copy(
                        notice = if (deleted) {
                            SettingsNotice.LOCAL_MODEL_DELETED
                        } else {
                            SettingsNotice.LOCAL_MODEL_DELETE_FAILED
                        },
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(notice = SettingsNotice.LOCAL_MODEL_DELETE_FAILED)
                }
            } finally {
                if (localModelJob === thisJob) {
                    _uiState.update {
                        it.copy(
                            localModelOperation = null,
                            localModelProgress = null,
                        )
                    }
                    localModelJob = null
                }
            }
        }
        localModelJob = job
    }

    private fun startLocalModelInstall(
        operation: LocalModelOperation,
        install: suspend (onProgress: (Long, Long) -> Unit) -> LocalModelInstallResult,
    ) {
        if (_uiState.value.isLocalModelBusy) {
            return
        }
        val job = viewModelScope.launch {
            val thisJob = coroutineContext[Job]
            _uiState.update {
                it.copy(
                    localModelOperation = operation,
                    localModelProgress = 0f,
                    notice = null,
                )
            }
            try {
                val result = install { copiedBytes, totalBytes ->
                    val progress = if (totalBytes > 0) {
                        (copiedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    }
                    _uiState.update { state ->
                        if (state.localModelOperation == operation) {
                            state.copy(localModelProgress = progress)
                        } else {
                            state
                        }
                    }
                }
                _uiState.update { it.copy(notice = result.toNotice()) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        notice = if (operation == LocalModelOperation.DOWNLOADING) {
                            SettingsNotice.LOCAL_MODEL_DOWNLOAD_FAILED
                        } else {
                            SettingsNotice.LOCAL_MODEL_IMPORT_FAILED
                        },
                    )
                }
            } finally {
                if (localModelJob === thisJob) {
                    _uiState.update {
                        it.copy(
                            localModelOperation = null,
                            localModelProgress = null,
                        )
                    }
                    localModelJob = null
                }
            }
        }
        localModelJob = job
    }

    private fun LocalModelInstallResult.toNotice(): SettingsNotice = when (this) {
        is LocalModelInstallResult.Success -> SettingsNotice.LOCAL_MODEL_READY
        is LocalModelInstallResult.Failure -> when (error) {
            LocalModelError.SOURCE_UNAVAILABLE -> SettingsNotice.LOCAL_MODEL_SOURCE_UNAVAILABLE
            LocalModelError.INSUFFICIENT_STORAGE -> SettingsNotice.LOCAL_MODEL_INSUFFICIENT_STORAGE
            LocalModelError.SIZE_MISMATCH -> SettingsNotice.LOCAL_MODEL_SIZE_MISMATCH
            LocalModelError.CHECKSUM_MISMATCH -> SettingsNotice.LOCAL_MODEL_CHECKSUM_MISMATCH
            LocalModelError.DOWNLOAD_FAILED -> SettingsNotice.LOCAL_MODEL_DOWNLOAD_FAILED
            LocalModelError.IO_ERROR -> SettingsNotice.LOCAL_MODEL_IMPORT_FAILED
        }
    }

    private fun launchOperation(
        successNotice: SettingsNotice,
        transform: (SettingsUiState) -> SettingsUiState = { it },
        operation: suspend () -> Unit,
    ) {
        if (_uiState.value.isSaving) {
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, notice = null) }
            try {
                operation()
                _uiState.update { state ->
                    transform(state).copy(
                        isSaving = false,
                        notice = successNotice,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        notice = SettingsNotice.OPERATION_FAILED,
                    )
                }
            }
        }
    }

    private fun loadAvailableEngines(): Set<AiEngineType> {
        return AiEngineType.entries
            .filter { engineAvailability.isAvailable(it) }
            .toSet()
    }

    private fun isValidHttpsBaseUrl(value: String): Boolean {
        val prefix = "https://"
        if (!value.startsWith(prefix, ignoreCase = true)) {
            return false
        }
        val hostAndPath = value.substring(prefix.length)
        return hostAndPath.isNotBlank() && !hostAndPath.startsWith("/")
    }
}
