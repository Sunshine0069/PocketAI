package com.example.pocketai.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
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
import com.example.pocketai.ui.Glyph
import com.example.pocketai.ui.PocketAction
import com.example.pocketai.ui.PocketMark
import com.example.pocketai.ui.theme.PocketaiTheme
import com.example.pocketai.viewmodel.ChatUiState
import com.example.pocketai.viewmodel.HomeWakeStatus
import com.example.pocketai.viewmodel.ChatViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Suppress("DEPRECATION")
@Composable
fun ChatRoute(
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    viewModel: ChatViewModel = viewModel(),
    onOpenVoiceChat: () -> Unit = {},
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
    val window = LocalWindowInfo.current
    val openVoiceChat by rememberUpdatedState(onOpenVoiceChat)
    var wakeStatus by remember { mutableStateOf(HomeWakeStatus.Idle) }
    var leaving by remember { mutableStateOf(false) }
    if (window.isWindowFocused && !leaving) {
        LaunchedEffect(lifecycleOwner, viewModel) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.watchHomeWake(onStatus = { wakeStatus = it }) {
                    if (!leaving && window.isWindowFocused &&
                        lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    ) {
                        leaving = true
                        openVoiceChat()
                    }
                }
            }
        }
    }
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

    if (uiState.pendingCloudAction != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCloudRequest,
            title = { Text(stringResource(R.string.chat_cloud_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.chat_cloud_body))
                    TextButton(onClick = viewModel::startNewChatWithDraft) {
                        Text(stringResource(R.string.chat_cloud_new))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmCloudRequest) {
                    Text(stringResource(R.string.chat_cloud_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCloudRequest) {
                    Text(stringResource(R.string.chat_history_delete_cancel))
                }
            },
        )
    }

    ChatScreen(
        state = uiState,
        onInputChange = viewModel::onInputChange,
        onSend = viewModel::sendMessage,
        onRepeatReply = viewModel::repeatLastReply,
        onStop = viewModel::stopGeneration,
        onNewConversation = viewModel::startNewConversation,
        onOpenSettings = { leaving = true; onOpenSettings() },
        onOpenVoiceChat = { leaving = true; openVoiceChat() },
        wakeStatus = wakeStatus,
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
    onRepeatReply: () -> Unit = {},
    onOpenVoiceChat: () -> Unit = {},
    wakeStatus: HomeWakeStatus = HomeWakeStatus.Idle,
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
                wakeStatus = wakeStatus,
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
                showPlayback = state.hasPlayback && !state.isGenerating,
                isListening = state.isListening,
                voiceEnabled = !state.isGenerating && !state.isLoadingHistory,
                onValueChange = onInputChange,
                onSend = onSend,
                onStop = onStop,
                onMicrophoneClick = onMicrophoneClick,
                onOpenVoiceChat = onOpenVoiceChat,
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
                        showSuggestions = state.input.isBlank() && !state.isListening,
                        onSuggestion = onInputChange,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }

                else -> {
                    MessageList(
                        messages = state.messages,
                        pendingReply = state.pendingReply,
                        onRepeatReply = onRepeatReply.takeIf {
                            !state.isListening && state.isSelectedEngineAvailable && !state.isGenerating
                        },
                        isGenerating = state.isGenerating,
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
    wakeStatus: HomeWakeStatus,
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
        navigationIcon = { PocketAction(Glyph.History, R.string.chat_history, onOpenConversationList) },
        title = {
            Column {
                Text(
                    stringResource(R.string.chat_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val tint = if (isSelectedEngineAvailable) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    Box(Modifier.size(7.dp).background(tint, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when (wakeStatus) {
                            HomeWakeStatus.Idle -> engineLabel
                            HomeWakeStatus.Listening -> stringResource(R.string.wake_home_active, engineLabel)
                            HomeWakeStatus.Paused -> stringResource(R.string.wake_home_paused, engineLabel)
                            HomeWakeStatus.NoPermission -> stringResource(R.string.wake_home_denied, engineLabel)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        actions = {
            PocketAction(Glyph.NewChat, R.string.chat_new_conversation, onNewConversation)
            PocketAction(Glyph.Settings, R.string.chat_settings, onOpenSettings)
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
                navigationIcon = { PocketAction(Glyph.Back, R.string.chat_history_back, onBack) },
                actions = {
                    PocketAction(
                        Glyph.NewChat,
                        R.string.chat_new_conversation,
                        onNewConversation,
                        enabled = state.deletingConversationId == null,
                    )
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
                    val groups = remember(state.conversations) {
                        val today = LocalDate.now()
                        val yesterday = today.minusDays(1)
                        val zone = ZoneId.systemDefault()
                        state.conversations.groupBy {
                            when (Instant.ofEpochMilli(it.updatedAtMillis).atZone(zone).toLocalDate()) {
                                today -> R.string.chat_history_today
                                yesterday -> R.string.chat_history_yesterday
                                else -> R.string.chat_history_earlier
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        groups.forEach { (label, conversations) ->
                            item(key = label, contentType = "day") {
                                Text(
                                    stringResource(label),
                                    modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            items(
                                items = conversations,
                                contentType = { "conversation" },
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
        PocketMark(Modifier.size(80.dp))
        Spacer(Modifier.height(18.dp))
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
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = deleteEnabled && !isDeleting,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isCurrent) colors.primaryContainer else colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (isCurrent) colors.primary.copy(alpha = 0.45f) else colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Glyph.Chat.vector, null, Modifier.size(20.dp), if (isCurrent) colors.primary else colors.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = conversation.title.ifBlank { stringResource(R.string.chat_history_untitled) },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = remember(conversation.updatedAtMillis) { formatConversationTime(conversation.updatedAtMillis) },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                    if (isCurrent) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.chat_history_current),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                        )
                    }
                }
            }
            if (isDeleting) {
                Box(Modifier.size(48.dp), Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            } else {
                PocketAction(Glyph.Delete, R.string.chat_history_delete, onDeleteClick, deleteEnabled)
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
    val time = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val pattern = if (time.year == LocalDate.now().year) "M月d日 HH:mm" else "yyyy/M/d HH:mm"
    return time.format(DateTimeFormatter.ofPattern(pattern))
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
private fun EmptyChatState(
    showSuggestions: Boolean,
    onSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PocketMark()
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.chat_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(if (showSuggestions) R.string.chat_empty_subtitle else R.string.chat_empty_draft),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (showSuggestions) {
            Spacer(Modifier.height(28.dp))
            Column(
                modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PromptSuggestion(Glyph.Idea, R.string.chat_prompt_idea, onSuggestion)
                PromptSuggestion(Glyph.Calendar, R.string.chat_prompt_plan, onSuggestion)
                PromptSuggestion(Glyph.Pen, R.string.chat_prompt_write, onSuggestion)
            }
        }
    }
}

@Composable
private fun PromptSuggestion(icon: Glyph, textRes: Int, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val text = stringResource(textRes)
    val (background, tint) = when (icon) {
        Glyph.Idea -> colors.secondaryContainer to colors.onSecondaryContainer
        Glyph.Pen -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.primaryContainer to colors.primary
    }
    Surface(
        onClick = { onSelect(text) },
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(36.dp).background(background, MaterialTheme.shapes.extraSmall), Alignment.Center) {
                Icon(icon.vector, null, Modifier.size(20.dp), tint)
            }
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(Glyph.Forward.vector, null, Modifier.size(18.dp), colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    pendingReply: ChatMessage?,
    onRepeatReply: (() -> Unit)?,
    isGenerating: Boolean,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // Keep the same reading position when the first delta arrives or the draft is saved.
    val turnId = messages.lastOrNull { it.role == ChatRole.USER }?.id
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var following by remember(turnId) { mutableStateOf(true) }

    LaunchedEffect(turnId, dragged, following) {
        if (dragged) {
            following = false
            return@LaunchedEffect
        }
        if (!following) {
            snapshotFlow { listState.canScrollForward }.first { !it }
            following = true
            return@LaunchedEffect
        }
        snapshotFlow { listState.layoutInfo }.collect { layout ->
            val last = layout.visibleItemsInfo.lastOrNull() ?: return@collect
            if (!listState.canScrollForward || listState.isScrollInProgress) return@collect
            val target = layout.totalItemsCount - 1
            if (last.index < target) {
                listState.scrollToItem(target)
            } else {
                // A single answer can grow taller than the viewport.
                val overflow = last.offset + last.size + layout.afterContentPadding - layout.viewportEndOffset
                if (overflow > 0) listState.scrollBy(overflow.toFloat())
            }
        }
    }

    Box(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = messages,
                key = { it.id },
                contentType = { it.role },
            ) { message ->
                ChatMessageBubble(
                    message = message,
                    onRepeat = onRepeatReply?.takeIf { message.id == messages.last().id },
                )
            }
            if (pendingReply != null) {
                item(key = pendingReply.id, contentType = ChatRole.ASSISTANT) {
                    Column {
                        ChatMessageBubble(message = pendingReply, renderMarkdown = false)
                        if (!isGenerating) {
                            Text(
                                text = stringResource(R.string.chat_partial_reply),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (onRepeatReply != null && messages.isNotEmpty()) {
                item(key = "reply-action", contentType = "action") {
                    TextButton(onClick = onRepeatReply) {
                        Icon(Glyph.Refresh.vector, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        val label = if (messages.last().role == ChatRole.USER) {
                            R.string.chat_retry_reply
                        } else {
                            R.string.chat_regenerate
                        }
                        Text(stringResource(label))
                    }
                }
            }
        }
        if (!following && !dragged) {
            Button(
                onClick = { following = true },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
                Text(stringResource(R.string.chat_jump_to_latest))
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    onRepeat: (() -> Unit)? = null,
    renderMarkdown: Boolean = true,
) {
    val context = LocalContext.current
    var showActions by remember(message.id) { mutableStateOf(false) }
    val actionsLabel = stringResource(R.string.chat_actions)
    val isUser = message.role == ChatRole.USER
    val bubbleColor = when (message.role) {
        ChatRole.USER -> MaterialTheme.colorScheme.primary
        ChatRole.ASSISTANT -> MaterialTheme.colorScheme.surfaceContainerLowest
        ChatRole.SYSTEM -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when (message.role) {
        ChatRole.USER -> MaterialTheme.colorScheme.onPrimary
        ChatRole.ASSISTANT -> MaterialTheme.colorScheme.onSurface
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
        modifier = Modifier.fillMaxWidth().padding(
            start = if (isUser) 36.dp else 0.dp,
            end = if (isUser) 0.dp else 16.dp,
        ),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Box {
            Surface(
                modifier = Modifier.widthIn(max = 520.dp),
                border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = bubbleShape,
                color = bubbleColor,
                contentColor = contentColor,
            ) {
                Text(
                    text = if (renderMarkdown && message.role == ChatRole.ASSISTANT) {
                        formattedReply(message.content)
                    } else {
                        AnnotatedString(message.content)
                    },
                    modifier = Modifier.combinedClickable(
                        onClickLabel = actionsLabel,
                        onLongClickLabel = actionsLabel,
                        onClick = { showActions = true },
                        onLongClick = { showActions = true },
                    ).padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = contentColor,
                )
            }
            DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.chat_copy)) },
                    onClick = {
                        showActions = false
                        val clip = ClipData.newPlainText(context.getString(R.string.app_name), message.content)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                        }
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                    },
                )
                if (onRepeat != null) {
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(if (isUser) R.string.chat_retry_reply else R.string.chat_regenerate))
                        },
                        onClick = {
                            showActions = false
                            onRepeat()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun formattedReply(source: String): AnnotatedString {
    val background = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.10f)
    return key(source, background) {
        val result by produceState(AnnotatedString(source)) {
            value = withContext(Dispatchers.Default) {
                try {
                    markdownText(source, background)
                } catch (_: RuntimeException) {
                    AnnotatedString(source)
                }
            }
        }
        result
    }
}

@Composable
private fun ChatInputBar(
    value: String,
    canSend: Boolean,
    isGenerating: Boolean,
    showPlayback: Boolean,
    isListening: Boolean,
    voiceEnabled: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMicrophoneClick: () -> Unit,
    onOpenVoiceChat: () -> Unit,
    onCancelVoiceInput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (isListening) colors.primary else colors.outlineVariant),
        shadowElevation = 2.dp,
    ) {
        Column {
            if (isListening || showPlayback) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(if (isListening) R.string.chat_voice_listening else R.string.chat_playback),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = if (isListening) onCancelVoiceInput else onStop) {
                        Text(stringResource(if (isListening) R.string.chat_voice_cancel else R.string.chat_stop_playback))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(5.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                IconButton(
                    enabled = isListening || voiceEnabled,
                    onClick = onMicrophoneClick,
                ) {
                    Icon(
                        if (isListening) Glyph.Done.vector else Glyph.Mic.vector,
                        stringResource(if (isListening) R.string.chat_voice_finish else R.string.chat_voice_input),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier.weight(1f),
                    enabled = !isListening,
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 4.dp)) {
                            if (value.isEmpty()) {
                                Text(
                                    stringResource(R.string.chat_input_placeholder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            field()
                        }
                    },
                )
                IconButton(onClick = onOpenVoiceChat, enabled = voiceEnabled && !isListening) {
                    Icon(
                        Glyph.Headphones.vector,
                        stringResource(R.string.voice_chat_title),
                        tint = if (voiceEnabled && !isListening) colors.primary
                            else colors.onSurface.copy(alpha = 0.38f),
                    )
                }
                FilledIconButton(
                    onClick = if (isGenerating) onStop else onSend,
                    enabled = isGenerating || canSend,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        disabledContainerColor = colors.surfaceContainerHigh,
                        disabledContentColor = colors.onSurfaceVariant.copy(alpha = 0.65f),
                    ),
                ) {
                    Icon(
                        if (isGenerating) Glyph.Stop.vector else Glyph.Send.vector,
                        stringResource(if (isGenerating) R.string.chat_stop else R.string.chat_send),
                        modifier = Modifier.size(if (isGenerating) 18.dp else 23.dp),
                    )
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
internal fun aiErrorMessage(error: AiError): String = when (error.kind) {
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
    AiErrorKind.ONLINE_TOOL -> error.detail ?: stringResource(R.string.chat_error_unknown)
    AiErrorKind.UNKNOWN -> stringResource(R.string.chat_error_unknown)
}

@Composable
internal fun voiceErrorMessage(error: VoiceInputError): String = when (error) {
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
internal fun speechErrorMessage(error: VoiceOutputError): String = when (error) {
    VoiceOutputError.CLOUD_KEY -> stringResource(R.string.voice_key_error)
    VoiceOutputError.CLOUD_LIMIT -> stringResource(R.string.voice_limit_error)
    VoiceOutputError.CLOUD_NETWORK -> stringResource(R.string.voice_network_error)
    VoiceOutputError.CLOUD_FAILED -> stringResource(R.string.voice_cloud_error)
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

@Preview(name = "会话历史 · 小屏", device = "spec:width=340dp,height=700dp,dpi=160")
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

@Preview(name = "空对话 · 小屏", device = "spec:width=360dp,height=760dp,dpi=160")
@Preview(name = "空对话", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun EmptyChatPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(),
            wakeStatus = HomeWakeStatus.Listening,
            onInputChange = {},
            onSend = {},
            onStop = {},
            onNewConversation = {},
        )
    }
}

@Preview(name = "聊天记录 · 深色", device = "spec:width=360dp,height=740dp,dpi=160", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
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

@Preview(name = "朗读中", device = "spec:width=320dp,height=640dp,dpi=160")
@Composable
private fun ChatPlaybackPreview() {
    PocketaiTheme {
        ChatScreen(
            state = ChatUiState(messages = previewMessages, hasPlayback = true, autoSpeak = true),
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

@Preview(name = "语音输入中 · 深色", device = "spec:width=320dp,height=640dp,dpi=160", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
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
