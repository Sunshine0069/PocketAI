package com.example.pocketai.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AppSettings
import com.example.pocketai.model.InstalledLocalModel
import com.example.pocketai.model.LocalModelSpec
import com.example.pocketai.model.LocalModelState
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.viewmodel.LocalModelOperation
import com.example.pocketai.viewmodel.SettingsNotice
import com.example.pocketai.viewmodel.SettingsUiState
import com.example.pocketai.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsRoute(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val modelFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalModel(uri.toString())
        }
    }

    SettingsScreen(
        state = uiState,
        onNavigateBack = onNavigateBack,
        onBaseUrlChange = viewModel::onBaseUrlChange,
        onModelNameChange = viewModel::onModelNameChange,
        onEngineChange = viewModel::onEngineChange,
        onAutoSpeakChange = viewModel::onAutoSpeakChange,
        onApiKeyChange = viewModel::onApiKeyChange,
        onSaveSettings = viewModel::saveGeneralSettings,
        onSaveApiKey = viewModel::saveApiKey,
        onClearApiKey = viewModel::clearApiKey,
        onPickLocalModelFile = { modelFilePicker.launch(arrayOf("*/*")) },
        onDownloadLocalModel = viewModel::downloadLocalModel,
        onCancelLocalModelOperation = viewModel::cancelLocalModelOperation,
        onDeleteLocalModel = viewModel::deleteLocalModel,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onNavigateBack: () -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onModelNameChange: (String) -> Unit,
    onEngineChange: (AiEngineType) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onSaveSettings: () -> Unit,
    onSaveApiKey: () -> Unit,
    onClearApiKey: () -> Unit,
    onPickLocalModelFile: () -> Unit = {},
    onDownloadLocalModel: () -> Unit = {},
    onCancelLocalModelOperation: () -> Unit = {},
    onDeleteLocalModel: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            SettingsTopBar(onNavigateBack = onNavigateBack)
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                state.notice?.let { notice ->
                    SettingsNoticeMessage(notice = notice)
                }
                if (state.isSaving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                SettingsSection(title = stringResource(R.string.settings_model_section)) {
                    OutlinedTextField(
                        value = state.baseUrl,
                        onValueChange = onBaseUrlChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                        label = {
                            Text(text = stringResource(R.string.settings_base_url_label))
                        },
                        supportingText = {
                            Text(text = stringResource(R.string.settings_base_url_hint))
                        },
                        singleLine = true,
                    )
                    ModelNameDropdown(
                        selectedModel = state.modelName,
                        enabled = !state.isSaving,
                        onModelSelected = onModelNameChange,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = stringResource(R.string.settings_engine_label),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val remoteAvailable = AiEngineType.REMOTE in state.availableEngines
                    val localAvailable = AiEngineType.LOCAL in state.availableEngines
                    EngineOption(
                        label = stringResource(R.string.chat_remote_model),
                        description = stringResource(R.string.settings_engine_remote_description),
                        selected = state.selectedEngine == AiEngineType.REMOTE,
                        enabled = !state.isSaving && !state.isLocalModelBusy && remoteAvailable,
                        onClick = { onEngineChange(AiEngineType.REMOTE) },
                    )
                    EngineOption(
                        label = stringResource(R.string.chat_local_model),
                        description = stringResource(
                            if (localAvailable) {
                                R.string.settings_engine_local_description_available
                            } else {
                                R.string.settings_engine_local_description_unavailable
                            },
                        ),
                        selected = state.selectedEngine == AiEngineType.LOCAL,
                        enabled = !state.isSaving && !state.isLocalModelBusy && localAvailable,
                        onClick = { onEngineChange(AiEngineType.LOCAL) },
                    )
                    if (!state.isSelectedEngineAvailable) {
                        Text(
                            text = stringResource(R.string.settings_engine_unavailable_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_auto_speak_label),
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = state.autoSpeak,
                            onCheckedChange = onAutoSpeakChange,
                            enabled = !state.isSaving,
                        )
                    }

                    Button(
                        onClick = onSaveSettings,
                        enabled = !state.isSaving && !state.isLocalModelBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.settings_save))
                    }
                }

                LocalModelSection(
                    state = state,
                    onPickModelFile = onPickLocalModelFile,
                    onDownloadModel = onDownloadLocalModel,
                    onCancelOperation = onCancelLocalModelOperation,
                    onDeleteModel = onDeleteLocalModel,
                )

                SettingsSection(title = stringResource(R.string.settings_api_key_section)) {
                    Text(
                        text = stringResource(
                            if (state.hasApiKey) {
                                R.string.settings_api_key_saved
                            } else {
                                R.string.settings_api_key_missing
                            },
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (state.hasApiKey) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    OutlinedTextField(
                        value = state.apiKeyInput,
                        onValueChange = onApiKeyChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSaving,
                        label = {
                            Text(text = stringResource(R.string.settings_api_key_label))
                        },
                        placeholder = {
                            Text(
                                text = stringResource(
                                    if (state.hasApiKey) {
                                        R.string.settings_api_key_new_placeholder
                                    } else {
                                        R.string.settings_api_key_placeholder
                                    },
                                ),
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onSaveApiKey,
                            enabled = !state.isSaving && state.apiKeyInput.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = stringResource(R.string.settings_save_api_key))
                        }
                        OutlinedButton(
                            onClick = onClearApiKey,
                            enabled = !state.isSaving && state.hasApiKey,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = stringResource(R.string.settings_clear_api_key))
                        }
                    }

                    Text(
                        text = stringResource(R.string.settings_api_key_security_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopBar(onNavigateBack: () -> Unit) {
    TopAppBar(
        title = {
            Text(text = stringResource(R.string.settings_title))
        },
        navigationIcon = {
            TextButton(onClick = onNavigateBack) {
                Text(text = stringResource(R.string.settings_back))
            }
        },
    )
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
                content()
            },
        )
    }
}

@Composable
private fun LocalModelSection(
    state: SettingsUiState,
    onPickModelFile: () -> Unit,
    onDownloadModel: () -> Unit,
    onCancelOperation: () -> Unit,
    onDeleteModel: () -> Unit,
) {
    val spec = LocalModelSpec.DEFAULT
    SettingsSection(title = stringResource(R.string.settings_local_model_section)) {
        Text(
            text = spec.displayName,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = stringResource(
                R.string.settings_local_model_details,
                spec.expectedSizeBytes / MEGABYTE,
                spec.contextTokens,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when (state.localModelState) {
            is LocalModelState.Ready -> {
                if (state.localModelOperation == null) {
                    Text(
                        text = stringResource(R.string.settings_local_model_ready),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedButton(
                        onClick = onDeleteModel,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.settings_local_model_delete))
                    }
                }
            }

            is LocalModelState.NotInstalled -> {
                if (state.localModelOperation == null) {
                    Text(
                        text = stringResource(R.string.settings_local_model_not_installed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onDownloadModel,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.settings_local_model_download,
                                spec.expectedSizeBytes / MEGABYTE,
                            ),
                        )
                    }
                    OutlinedButton(
                        onClick = onPickModelFile,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.settings_local_model_import))
                    }
                }
            }
        }

        val operation = state.localModelOperation
        if (operation != null) {
            val statusRes = when (operation) {
                LocalModelOperation.IMPORTING -> R.string.settings_local_model_importing
                LocalModelOperation.DOWNLOADING -> R.string.settings_local_model_downloading
                LocalModelOperation.DELETING -> R.string.settings_local_model_deleting
            }
            val progressText = state.localModelProgress?.let { progress ->
                val percent = (progress * 100).roundToInt().coerceIn(0, 100)
                "${stringResource(statusRes)} $percent%"
            } ?: stringResource(statusRes)
            Text(
                text = progressText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (operation != LocalModelOperation.DELETING) {
                OutlinedButton(
                    onClick = onCancelOperation,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.settings_local_model_cancel))
                }
            }
        }

        Text(
            text = stringResource(R.string.settings_local_model_security_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelNameDropdown(
    selectedModel: String,
    enabled: Boolean,
    onModelSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = {
            if (enabled) {
                expanded = !expanded
            }
        },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selectedModel,
            onValueChange = {},
            modifier = Modifier
                .menuAnchor(
                    type = ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                    enabled = enabled,
                )
                .fillMaxWidth(),
            enabled = enabled,
            readOnly = true,
            label = {
                Text(text = stringResource(R.string.settings_model_name_label))
            },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            singleLine = true,
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            AppSettings.SUPPORTED_MODEL_NAMES.forEach { modelName ->
                DropdownMenuItem(
                    text = { Text(text = modelName) },
                    onClick = {
                        onModelSelected(modelName)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
private fun EngineOption(
    label: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
        )
        Column(
            modifier = Modifier.padding(start = 8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled || selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsNoticeMessage(notice: SettingsNotice) {
    val messageRes = when (notice) {
        SettingsNotice.SETTINGS_SAVED -> R.string.settings_notice_saved
        SettingsNotice.API_KEY_SAVED -> R.string.settings_notice_api_key_saved
        SettingsNotice.API_KEY_CLEARED -> R.string.settings_notice_api_key_cleared
        SettingsNotice.INVALID_BASE_URL -> R.string.settings_notice_invalid_base_url
        SettingsNotice.API_KEY_REQUIRED -> R.string.settings_notice_api_key_required
        SettingsNotice.ENGINE_UNAVAILABLE -> R.string.settings_notice_engine_unavailable
        SettingsNotice.LOCAL_MODEL_READY -> R.string.settings_notice_local_model_ready
        SettingsNotice.LOCAL_MODEL_DELETED -> R.string.settings_notice_local_model_deleted
        SettingsNotice.LOCAL_MODEL_SOURCE_UNAVAILABLE -> R.string.settings_notice_local_model_source_unavailable
        SettingsNotice.LOCAL_MODEL_INSUFFICIENT_STORAGE -> R.string.settings_notice_local_model_insufficient_storage
        SettingsNotice.LOCAL_MODEL_SIZE_MISMATCH -> R.string.settings_notice_local_model_size_mismatch
        SettingsNotice.LOCAL_MODEL_CHECKSUM_MISMATCH -> R.string.settings_notice_local_model_checksum_mismatch
        SettingsNotice.LOCAL_MODEL_DOWNLOAD_FAILED -> R.string.settings_notice_local_model_download_failed
        SettingsNotice.LOCAL_MODEL_IMPORT_FAILED -> R.string.settings_notice_local_model_import_failed
        SettingsNotice.LOCAL_MODEL_DELETE_FAILED -> R.string.settings_notice_local_model_delete_failed
        SettingsNotice.OPERATION_FAILED -> R.string.settings_notice_operation_failed
    }
    Text(
        text = stringResource(messageRes),
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium,
        color = if (notice.isError) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary
        },
    )
}

@Preview(name = "设置页面（本地模型已就绪）", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsLocalModelReadyPreview() {
    PocketaiTheme {
        SettingsScreen(
            state = SettingsUiState(
                isLoading = false,
                selectedEngine = AiEngineType.LOCAL,
                availableEngines = setOf(AiEngineType.REMOTE, AiEngineType.LOCAL),
                localModelState = LocalModelState.Ready(
                    InstalledLocalModel(
                        spec = LocalModelSpec.DEFAULT,
                        filePath = "",
                        sizeBytes = LocalModelSpec.DEFAULT.expectedSizeBytes,
                    ),
                ),
                hasApiKey = true,
            ),
            onNavigateBack = {},
            onBaseUrlChange = {},
            onModelNameChange = {},
            onEngineChange = {},
            onAutoSpeakChange = {},
            onApiKeyChange = {},
            onSaveSettings = {},
            onSaveApiKey = {},
            onClearApiKey = {},
        )
    }
}

@Preview(name = "设置页面（下载本地模型）", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsLocalModelDownloadingPreview() {
    PocketaiTheme {
        SettingsScreen(
            state = SettingsUiState(
                isLoading = false,
                hasApiKey = true,
                localModelOperation = LocalModelOperation.DOWNLOADING,
                localModelProgress = 0.42f,
            ),
            onNavigateBack = {},
            onBaseUrlChange = {},
            onModelNameChange = {},
            onEngineChange = {},
            onAutoSpeakChange = {},
            onApiKeyChange = {},
            onSaveSettings = {},
            onSaveApiKey = {},
            onClearApiKey = {},
        )
    }
}

@Preview(name = "设置页面（本地不可用）", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsLocalUnavailablePreview() {
    PocketaiTheme {
        SettingsScreen(
            state = SettingsUiState(
                isLoading = false,
                selectedEngine = AiEngineType.LOCAL,
                hasApiKey = true,
            ),
            onNavigateBack = {},
            onBaseUrlChange = {},
            onModelNameChange = {},
            onEngineChange = {},
            onAutoSpeakChange = {},
            onApiKeyChange = {},
            onSaveSettings = {},
            onSaveApiKey = {},
            onClearApiKey = {},
        )
    }
}

private const val MEGABYTE = 1024 * 1024

@Preview(name = "设置页面", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsPreview() {
    PocketaiTheme {
        SettingsScreen(
            state = SettingsUiState(
                isLoading = false,
                hasApiKey = true,
            ),
            onNavigateBack = {},
            onBaseUrlChange = {},
            onModelNameChange = {},
            onEngineChange = {},
            onAutoSpeakChange = {},
            onApiKeyChange = {},
            onSaveSettings = {},
            onSaveApiKey = {},
            onClearApiKey = {},
        )
    }
}
