package com.example.pocketai.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.pocketai.R
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.ConversationSummary
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutputError
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.viewmodel.ChatUiState
import com.example.pocketai.viewmodel.ChatViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Suppress("DEPRECATION")
@Composable
fun ChatRoute(
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    viewModel: ChatViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.startVoiceInput()
        } else {
            viewModel.onVoicePermissionDenied()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onChatScreenVisible()
                Lifecycle.Event.ON_STOP -> viewModel.onChatScreenHidden()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.onChatScreenVisible()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onChatScreenHidden()
        }
    }

    val onMicrophoneClick = {
        when {
            uiState.isListening -> viewModel.stopVoiceInput()
            else -> {
                viewModel.stopSpeaking()
                if (
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    viewModel.startVoiceInput()
                } else {
                    recordAudioPermissionLauncher.launch(
                        Manifest.permission.RECORD_AUDIO,
                    )
                }
            }
        }
    }

    ChatScreen(
        state = uiState,
        onInputChange = viewModel::onInputChange,
        onSend = viewModel::sendMessage,
        onStop = viewModel::stopGeneration,
        onNewConversation = viewModel::startNewConversation,
        onOpenSettings = onOpenSettings,
        onDismissError = viewModel::dismissError,
        onMicrophoneClick = onMicrophoneClick,
        onCancelVoiceInput = viewModel::cancelVoiceInput,
        onDismissVoiceError = viewModel::dismissVoiceError,
        onDismissSpeechError = viewModel::dismissSpeechError,
        onOpenConversationList = viewModel::openConversationList,
        onCloseConversationList = viewModel::closeConversationList,
        onSelectConversation = viewModel::selectConversation,
        onDeleteConversation = viewModel::deleteConversation,
        onRetryLoadConversations = viewModel::retryLoadConversations,
        onDismissConversationError = viewModel::dismissConversationError,
        modifier = modifier,
    )
}

@Composable
fun ChatScreen(
    state: ChatUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onNewConversation: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onMicrophoneClick: () -> Unit = {},
    onCancelVoiceInput: () -> Unit = {},
    onDismissVoiceError: () -> Unit = {},
    onDismissSpeechError: () -> Unit = {},
    onOpenConversationList: () -> Unit = {},
    onCloseConversationList: () -> Unit = {},
    onSelectConversation: (String) -> Unit = {},
    onDeleteConversation: (String) -> Unit = {},
    onRetryLoadConversations: () -> Unit = {},
    onDismissConversationError: () -> Unit = {},
) {
    BackHandler(enabled = state.showConversationList) {
        onCloseConversationList()
    }

    if (state.showConversationList) {
        ConversationHistoryScreen(
            state = state,
            modifier = modifier,
            onBack = onCloseConversationList,
            onNewConversation = onNewConversation,
            onSelectConversation = onSelectConversation,
            onDeleteConversation = onDeleteConversation,
            onRetryLoadConversations = onRetryLoadConversations,
            onDismissConversationError = onDismissConversationError,
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ChatTopBar(
                selectedEngine = state.selectedEngine,
                isSelectedEngineAvailable = state.isSelectedEngineAvailable,
                onOpenConversationList = onOpenConversationList,
                onNewConversation = onNewConversation,
                onOpenSettings = onOpenSettings,
            )
        },
        bottomBar = {
            ChatInputBar(
                value = state.input,
                canSend = state.canSend,
                isGenerating = state.isGenerating,
                isListening = state.isListening,
                voiceEnabled = !state.isGenerating && !state.isLoadingHistory,
                onValueChange = onInputChange,
                onSend = onSend,
                onStop = onStop,
                onMicrophoneClick = onMicrophoneClick,
                onCancelVoiceInput = onCancelVoiceInput,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            if (state.isGenerating) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (!state.isSelectedEngineAvailable) {
                EngineUnavailableBanner(onOpenSettings = onOpenSettings)
            }
            when {
                state.isLoadingHistory -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                state.messages.isEmpty() -> {
                    EmptyChatState(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }

                else -> {
                    MessageList(
                        messages = state.messages,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
            state.error?.let { error ->
                ChatErrorBanner(
                    error = error,
                    onDismiss = onDismissError,
                )
            }
            state.voiceError?.let { error ->
                VoiceErrorBanner(
                    error = error,
                    onDismiss = onDismissVoiceError,
                )
            }
            state.speechError?.let { error ->
                SpeechErrorBanner(
                    error = error,
                    onDismiss = onDismissSpeechError,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    selectedEngine: AiEngineType,
    isSelectedEngineAvailable: Boolean,
    onOpenConversationList: () -> Unit,
    onNewConversation: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val engineLabel = if (isSelectedEngineAvailable) {
        stringResource(selectedEngine.labelRes())
    } else {
        stringResource(
            R.string.chat_engine_unavailable_status,
            stringResource(selectedEngine.labelRes()),
        )
    }
    TopAppBar(
        navigationIcon = {
            TextButton(onClick = onOpenConversationList) {
                Text(text = stringResource(R.string.chat_history))
            }
        },
        title = {
            Column {
                Text(
                    text = stringResource(R.string.chat_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = engineLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelectedEngineAvailable) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
        },
        actions = {
            TextButton(onClick = onOpenSettings) {
                Text(text = stringResource(R.string.chat_settings))
            }
            TextButton(onClick = onNewConversation) {
                Text(text = stringResource(R.string.chat_new_conversation))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConversationHistoryScreen(
    state: ChatUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onNewConversation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onRetryLoadConversations: () -> Unit,
    onDismissConversationError: () -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<ConversationSummary?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.chat_history_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(text = stringResource(R.string.chat_history_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = onNewConversation,
                        enabled = state.deletingConversationId == null,
                    ) {
                        Text(text = stringResource(R.string.chat_new_conversation))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            if (state.conversationError) {
                ConversationErrorBanner(
                    onRetry = onRetryLoadConversations,
                    onDismiss = onDismissConversationError,
                )
            }
            when {
                state.isLoadingConversations -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                state.conversations.isEmpty() -> {
                    EmptyConversationHistory(
                        modifier = Modifier.weight(1f),
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = state.conversations,
                            key = { it.id },
                        ) { conversation ->
                            ConversationHistoryItem(
                                conversation = conversation,
                                isCurrent = conversation.id == state.currentConversationId,
                                isDeleting = conversation.id == state.deletingConversationId,
                                deleteEnabled = state.deletingConversationId == null,
                                onClick = { onSelectConversation(conversation.id) },
                                onDeleteClick = { pendingDelete = conversation },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(text = stringResource(R.string.chat_history_delete_title))
            },
            text = {
                Text(text = stringResource(R.string.chat_history_delete_message))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteConversation(conversation.id)
                    },
                ) {
                    Text(
                        text = stringResource(R.string.chat_history_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(text = stringResource(R.string.chat_history_delete_cancel))
                }
            },
        )
    }
}

@Composable
private fun EmptyConversationHistory(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.chat_history_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.chat_history_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ConversationHistoryItem(
    conversation: ConversationSummary,
    isCurrent: Boolean,
    isDeleting: Boolean,
    deleteEnabled: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val containerColor = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isCurrent) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = deleteEnabled && !isDeleting,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                start = 16.dp,
                top = 12.dp,
                bottom = 12.dp,
                end = 4.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = conversation.title.ifBlank {
                            stringResource(R.string.chat_history_untitled)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isCurrent) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.chat_history_current),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatConversationTime(conversation.updatedAtMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.75f),
                )
            }
            TextButton(
                onClick = onDeleteClick,
                enabled = deleteEnabled && !isDeleting,
            ) {
                if (isDeleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.chat_history_delete),
                        color = if (deleteEnabled) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationErrorBanner(
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                top = 6.dp,
                bottom = 6.dp,
                end = 4.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.chat_history_operation_failed),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onRetry) {
                Text(
                    text = stringResource(R.string.chat_history_retry),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.chat_dismiss_error),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

private fun formatConversationTime(millis: Long): String {
    return SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(millis))
}

@Composable
private fun EngineUnavailableBanner(
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                top = 6.dp,
                bottom = 6.dp,
                end = 4.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.chat_engine_unavailable_guidance),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onOpenSettings) {
                Text(
                    text = stringResource(R.string.chat_engine_unavailable_action),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun EmptyChatState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.size(72.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.chat_ai_badge),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.chat_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            items = messages,
            key = { it.id },
        ) { message ->
            ChatMessageBubble(message = message)
        }
    }
}

@Composable
private fun ChatMessageBubble(message: ChatMessage) {
    val isUser = message.role == ChatRole.USER
    val bubbleColor = when (message.role) {
        ChatRole.USER -> MaterialTheme.colorScheme.primary
        ChatRole.ASSISTANT -> MaterialTheme.colorScheme.surfaceVariant
        ChatRole.SYSTEM -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when (message.role) {
        ChatRole.USER -> MaterialTheme.colorScheme.onPrimary
        ChatRole.ASSISTANT -> MaterialTheme.colorScheme.onSurfaceVariant
        ChatRole.SYSTEM -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val bubbleShape = if (isUser) {
        RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomEnd = 4.dp,
            bottomStart = 20.dp,
        )
    } else {
        RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomEnd = 20.dp,
            bottomStart = 4.dp,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = bubbleShape,
            color = bubbleColor,
            contentColor = contentColor,
        ) {
            Text(
                text = message.content,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun ChatInputBar(
    value: String,
    canSend: Boolean,
    isGenerating: Boolean,
    isListening: Boolean,
    voiceEnabled: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMicrophoneClick: () -> Unit,
    onCancelVoiceInput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Column {
            if (isListening) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.chat_voice_listening),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = onCancelVoiceInput) {
                        Text(text = stringResource(R.string.chat_voice_cancel))
                    }
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f),
                    enabled = !isListening,
                    placeholder = {
                        Text(text = stringResource(R.string.chat_input_placeholder))
                    },
                    maxLines = 5,
                    shape = RoundedCornerShape(20.dp),
                )
                OutlinedButton(
                    onClick = onMicrophoneClick,
                    enabled = isListening || voiceEnabled,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(56.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isListening) {
                                R.string.chat_voice_finish
                            } else {
                                R.string.chat_voice_input
                            },
                        ),
                    )
                }
                if (isGenerating) {
                    OutlinedButton(
                        onClick = onStop,
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text(text = stringResource(R.string.chat_stop))
                    }
                } else {
                    Button(
                        onClick = onSend,
                        enabled = canSend,
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text(text = stringResource(R.string.chat_send))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatErrorBanner(
    error: AiError,
    onDismiss: () -> Unit,
) {
    ErrorBanner(
        message = aiErrorMessage(error),
        onDismiss = onDismiss,
    )
}

@Composable
private fun VoiceErrorBanner(
    error: VoiceInputError,
    onDismiss: () -> Unit,
) {
    ErrorBanner(
        message = voiceErrorMessage(error),
        onDismiss = onDismiss,
    )
}

@Composable
private fun SpeechErrorBanner(
    error: VoiceOutputError,
    onDismiss: () -> Unit,
) {
    ErrorBanner(
        message = speechErrorMessage(error),
        onDismiss = onDismiss,
    )
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(
                start = 14.dp,
                top = 6.dp,
                bottom = 6.dp,
                end = 4.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.chat_dismiss_error),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun aiErrorMessage(error: AiError): String = when (error.kind) {
    AiErrorKind.MISSING_API_KEY -> stringResource(R.string.chat_error_missing_api_key)
    AiErrorKind.INVALID_CONFIGURATION -> stringResource(R.string.chat_error_invalid_configuration)
    AiErrorKind.NETWORK -> stringResource(R.string.chat_error_network)
    AiErrorKind.TIMEOUT -> stringResource(R.string.chat_error_timeout)
    AiErrorKind.AUTHENTICATION -> stringResource(R.string.chat_error_authentication)
    AiErrorKind.RATE_LIMITED -> stringResource(R.string.chat_error_rate_limited)
    AiErrorKind.SERVER_ERROR -> stringResource(
        R.string.chat_error_server,
        error.statusCode ?: 0,
    )
    AiErrorKind.API_REJECTED -> error.detail?.let {
        stringResource(R.string.chat_error_api_rejected_detail, it)
    } ?: stringResource(R.string.chat_error_api_rejected)
    AiErrorKind.INVALID_RESPONSE -> stringResource(R.string.chat_error_invalid_response)
    AiErrorKind.EMPTY_RESPONSE -> stringResource(R.string.chat_error_empty_response)
    AiErrorKind.ENGINE_UNAVAILABLE -> stringResource(R.string.chat_error_engine_unavailable)
    AiErrorKind.LOCAL_MODEL_NOT_INSTALLED -> stringResource(R.string.chat_error_local_model_not_installed)
    AiErrorKind.LOCAL_MODEL_LOAD_FAILED -> stringResource(R.string.chat_error_local_model_load_failed)
    AiErrorKind.LOCAL_MODEL_INFERENCE_FAILED -> stringResource(
        R.string.chat_error_local_model_inference_failed,
    )
    AiErrorKind.UNKNOWN -> stringResource(R.string.chat_error_unknown)
}

@Composable
private fun voiceErrorMessage(error: VoiceInputError): String = when (error) {
    VoiceInputError.NOT_AVAILABLE -> stringResource(R.string.chat_voice_error_not_available)
    VoiceInputError.PERMISSION_DENIED -> stringResource(R.string.chat_voice_error_permission_denied)
    VoiceInputError.NO_MATCH -> stringResource(R.string.chat_voice_error_no_match)
    VoiceInputError.NETWORK -> stringResource(R.string.chat_voice_error_network)
    VoiceInputError.AUDIO -> stringResource(R.string.chat_voice_error_audio)
    VoiceInputError.BUSY -> stringResource(R.string.chat_voice_error_busy)
    VoiceInputError.LANGUAGE_UNAVAILABLE -> stringResource(R.string.chat_voice_error_language_unavailable)
    VoiceInputError.UNKNOWN -> stringResource(R.string.chat_voice_error_unknown)
}

@Composable
private fun speechErrorMessage(error: VoiceOutputError): String = when (error) {
    VoiceOutputError.NOT_AVAILABLE -> stringResource(R.string.chat_speech_error_not_available)
    VoiceOutputError.LANGUAGE_UNAVAILABLE -> stringResource(
        R.string.chat_speech_error_language_unavailable,
    )
    VoiceOutputError.SYNTHESIS_FAILED -> stringResource(
        R.string.chat_speech_error_synthesis_failed,
    )
}

private fun AiEngineType.labelRes(): Int = when (this) {
    AiEngineType.REMOTE -> R.string.chat_remote_model
    AiEngineType.LOCAL -> R.string.chat_local_model
}

private val previewConversations = listOf(
    ConversationSummary(
        id = "preview-1",
        title = "帮我解释一下 Kotlin Flow。",
        createdAtMillis = 1_766_000_000_000L,
        updatedAtMillis = 1_766_000_300_000L,
    ),
    ConversationSummary(
        id = "preview-2",
        title = "",
        createdAtMillis = 1_765_990_000_000L,
        updatedAtMillis = 1_765_999_000_000L,
    ),
)

private val previewMessages = listOf(
    ChatMessage(
        id = "preview-user",
        role = ChatRole.USER,
        content = "帮我解释一下 Kotlin Flow。",
        createdAtMillis = 1L,
    ),
    ChatMessage(
        id = "preview-assistant",
        role = ChatRole.ASSISTANT,
        content = "Flow 是 Kotlin 协程提供的冷数据流，可以按顺序异步发出多个值。",
        createdAtMillis = 2L,
    ),
)

@Preview(name = "会话历史", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ConversationHistoryPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                conversations = previewConversations,
                currentConversationId = "preview-1",
                showConversationList = true,
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "会话历史（空）", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EmptyConversationHistoryPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(showConversationList = true),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "本地模型不可用", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LocalModelUnavailablePreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                messages = previewMessages,
                input = "本地模型什么时候可用？",
                selectedEngine = AiEngineType.LOCAL,
                isSelectedEngineAvailable = false,
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "空对话", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EmptyChatPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "聊天记录", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ConversationPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                messages = previewMessages,
                input = "可以再举一个例子吗？",
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "请求失败", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ErrorPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                messages = previewMessages,
                error = AiError(AiErrorKind.AUTHENTICATION),
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "播报失败", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SpeechErrorPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                messages = previewMessages,
                speechError = VoiceOutputError.NOT_AVAILABLE,
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "语音输入中", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun VoiceListeningPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                messages = previewMessages,
                input = "帮我查一下今天的天气",
                isListening = true,
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "生成中", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun GeneratingPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(
                messages = previewMessages,
                input = "可以再举一个例子吗？",
                isGenerating = true,
            ),
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}
