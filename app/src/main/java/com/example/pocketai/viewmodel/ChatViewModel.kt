package com.example.pocketai.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.data.voice.TextToSpeechSpeaker
import com.example.pocketai.data.voice.VoiceInputEvent
import com.example.pocketai.data.voice.VoiceRecognizer
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.VoiceInputError
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as PocketAiApplication).container
    private val settingsRepository = container.settingsRepository
    private val chatRepository = container.chatRepository
    private val engineAvailability = container.engineAvailability
    private val voiceRecognizer: VoiceRecognizer = container.createVoiceRecognizer()
    private val speechSpeaker: TextToSpeechSpeaker = container.createTextToSpeechSpeaker()
    private var generationJob: Job? = null
    private var historyLoadJob: Job? = null
    private var conversationCreationJob: Job? = null
    private var conversationListJob: Job? = null
    private var conversationDeleteJob: Job? = null
    private var voiceBaseInput: String = ""
    private var autoSpeakEnabled: Boolean = false
    private var isChatScreenVisible: Boolean = false

    private val _uiState = MutableStateFlow(ChatUiState(isLoadingHistory = true))
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        observeSettings()
        observeVoiceEvents()
        observeSpeechErrors()
        loadLatestConversation()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            try {
                combine(
                    settingsRepository.settings,
                    engineAvailability.availableEngines,
                ) { settings, availableEngines ->
                    Triple(
                        settings.selectedEngine,
                        settings.autoSpeak,
                        settings.selectedEngine in availableEngines,
                    )
                }
                    .distinctUntilChanged()
                    .collect { (engine, autoSpeak, engineAvailable) ->
                        autoSpeakEnabled = autoSpeak
                        _uiState.update {
                            it.copy(
                                selectedEngine = engine,
                                isSelectedEngineAvailable = engineAvailable,
                            )
                        }
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Keep the default engine and auto-speak setting if settings cannot be read.
            }
        }
    }

    private fun observeVoiceEvents() {
        viewModelScope.launch {
            voiceRecognizer.events.collect { event ->
                handleVoiceEvent(event)
            }
        }
    }

    private fun observeSpeechErrors() {
        viewModelScope.launch {
            speechSpeaker.errors.collect { error ->
                _uiState.update { it.copy(speechError = error) }
            }
        }
    }

    private fun handleVoiceEvent(event: VoiceInputEvent) {
        when (event) {
            is VoiceInputEvent.PartialResult -> {
                val combinedInput = combineVoiceText(voiceBaseInput, event.text)
                _uiState.update {
                    it.copy(
                        input = combinedInput,
                        isListening = true,
                        voiceError = null,
                    )
                }
            }

            is VoiceInputEvent.FinalResult -> {
                val combinedInput = combineVoiceText(voiceBaseInput, event.text)
                voiceBaseInput = ""
                _uiState.update {
                    it.copy(
                        input = combinedInput,
                        isListening = false,
                        voiceError = null,
                    )
                }
            }

            is VoiceInputEvent.Error -> {
                val restoredInput = voiceBaseInput
                voiceBaseInput = ""
                _uiState.update {
                    it.copy(
                        input = restoredInput,
                        isListening = false,
                        voiceError = event.error,
                    )
                }
            }
        }
    }

    private fun combineVoiceText(baseInput: String, recognizedText: String): String {
        val prefix = baseInput.trimEnd()
        val addition = recognizedText.trim()
        return when {
            addition.isEmpty() -> baseInput
            prefix.isEmpty() -> addition
            else -> "$prefix $addition"
        }
    }

    private fun loadLatestConversation() {
        historyLoadJob = viewModelScope.launch {
            try {
                val conversation = chatRepository.getLatestConversation()
                _uiState.update {
                    it.copy(
                        currentConversationId = conversation?.id,
                        messages = conversation?.messages.orEmpty(),
                        isLoadingHistory = false,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingHistory = false,
                        error = AiError(AiErrorKind.UNKNOWN),
                    )
                }
            }
        }
    }

    fun openConversationList() {
        cancelVoiceInput()
        speechSpeaker.stop()
        conversationListJob?.cancel()
        _uiState.update {
            it.copy(
                showConversationList = true,
                isLoadingConversations = true,
                conversationError = false,
            )
        }
        conversationListJob = viewModelScope.launch {
            loadConversationSummaries()
        }
    }

    fun closeConversationList() {
        conversationListJob?.cancel()
        conversationListJob = null
        _uiState.update {
            it.copy(
                showConversationList = false,
                isLoadingConversations = false,
                conversationError = false,
            )
        }
    }

    fun retryLoadConversations() {
        if (!_uiState.value.showConversationList) {
            return
        }
        conversationListJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingConversations = true,
                conversationError = false,
            )
        }
        conversationListJob = viewModelScope.launch {
            loadConversationSummaries()
        }
    }

    fun dismissConversationError() {
        _uiState.update { it.copy(conversationError = false) }
    }

    private suspend fun loadConversationSummaries() {
        try {
            val conversations = chatRepository.getConversations()
            _uiState.update {
                it.copy(
                    conversations = conversations,
                    isLoadingConversations = false,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    isLoadingConversations = false,
                    conversationError = true,
                )
            }
        }
    }

    fun selectConversation(conversationId: String) {
        if (_uiState.value.currentConversationId == conversationId) {
            closeConversationList()
            return
        }
        cancelVoiceInput()
        speechSpeaker.stop()
        generationJob?.cancel()
        generationJob = null
        conversationCreationJob?.cancel()
        conversationCreationJob = null
        historyLoadJob?.cancel()
        conversationListJob?.cancel()
        conversationListJob = null

        _uiState.update {
            it.copy(
                currentConversationId = conversationId,
                messages = emptyList(),
                input = "",
                isGenerating = false,
                isLoadingHistory = true,
                showConversationList = false,
                isLoadingConversations = false,
                error = null,
                voiceError = null,
                speechError = null,
                conversationError = false,
            )
        }

        historyLoadJob = viewModelScope.launch {
            try {
                val conversation = chatRepository.getConversation(conversationId)
                if (_uiState.value.currentConversationId != conversationId) {
                    return@launch
                }
                if (conversation == null) {
                    _uiState.update {
                        it.copy(
                            currentConversationId = null,
                            messages = emptyList(),
                            isLoadingHistory = false,
                            error = AiError(AiErrorKind.UNKNOWN),
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            messages = conversation.messages,
                            isLoadingHistory = false,
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (_uiState.value.currentConversationId == conversationId) {
                    _uiState.update {
                        it.copy(
                            isLoadingHistory = false,
                            error = AiError(AiErrorKind.UNKNOWN),
                        )
                    }
                }
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        if (_uiState.value.deletingConversationId != null) {
            return
        }
        _uiState.update {
            it.copy(
                deletingConversationId = conversationId,
                conversationError = false,
            )
        }
        conversationDeleteJob = viewModelScope.launch {
            try {
                chatRepository.deleteConversation(conversationId)
                val deletedCurrent = _uiState.value.currentConversationId == conversationId
                if (deletedCurrent) {
                    cancelVoiceInput()
                    speechSpeaker.stop()
                    generationJob?.cancel()
                    generationJob = null
                    conversationCreationJob?.cancel()
                    conversationCreationJob = null
                }
                val conversations = chatRepository.getConversations()
                if (deletedCurrent) {
                    val latest = chatRepository.getLatestConversation()
                    _uiState.update {
                        it.copy(
                            conversations = conversations,
                            deletingConversationId = null,
                            currentConversationId = latest?.id,
                            messages = latest?.messages.orEmpty(),
                            input = "",
                            isLoadingHistory = false,
                            isGenerating = false,
                            error = null,
                            voiceError = null,
                            speechError = null,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            conversations = conversations,
                            deletingConversationId = null,
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        deletingConversationId = null,
                        conversationError = true,
                    )
                }
            }
        }
    }

    fun onInputChange(value: String) {
        if (_uiState.value.isListening) {
            return
        }
        _uiState.update {
            it.copy(
                input = value,
                error = null,
                voiceError = null,
                speechError = null,
            )
        }
    }

    fun startVoiceInput() {
        val state = _uiState.value
        if (state.isListening || state.isGenerating || state.isLoadingHistory) {
            return
        }
        speechSpeaker.stop()
        if (!voiceRecognizer.isAvailable()) {
            _uiState.update {
                it.copy(voiceError = VoiceInputError.NOT_AVAILABLE)
            }
            return
        }

        voiceBaseInput = state.input
        _uiState.update {
            it.copy(
                isListening = true,
                voiceError = null,
                speechError = null,
            )
        }
        voiceRecognizer.startListening()
    }

    fun stopVoiceInput() {
        if (_uiState.value.isListening) {
            voiceRecognizer.stopListening()
        }
    }

    fun cancelVoiceInput() {
        if (!_uiState.value.isListening) {
            return
        }
        voiceRecognizer.cancel()
        val restoredInput = voiceBaseInput
        voiceBaseInput = ""
        _uiState.update {
            it.copy(
                input = restoredInput,
                isListening = false,
                voiceError = null,
            )
        }
    }

    fun onVoicePermissionDenied() {
        _uiState.update {
            it.copy(
                isListening = false,
                voiceError = VoiceInputError.PERMISSION_DENIED,
            )
        }
    }

    fun dismissVoiceError() {
        _uiState.update { it.copy(voiceError = null) }
    }

    fun dismissSpeechError() {
        _uiState.update { it.copy(speechError = null) }
    }

    fun stopSpeaking() {
        speechSpeaker.stop()
    }

    fun onChatScreenVisible() {
        isChatScreenVisible = true
    }

    fun onChatScreenHidden() {
        isChatScreenVisible = false
        cancelVoiceInput()
        speechSpeaker.release()
    }

    fun sendMessage() {
        val currentState = _uiState.value
        val content = currentState.input.trim()
        if (
            content.isEmpty() ||
            currentState.isGenerating ||
            currentState.isLoadingHistory ||
            currentState.isListening ||
            currentState.showConversationList
        ) {
            return
        }
        if (!currentState.isSelectedEngineAvailable) {
            _uiState.update {
                it.copy(error = AiError(AiErrorKind.ENGINE_UNAVAILABLE))
            }
            return
        }
        speechSpeaker.stop()

        val conversationId = currentState.currentConversationId
            ?: UUID.randomUUID().toString()
        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = ChatRole.USER,
            content = content,
        )
        _uiState.update { state ->
            state.copy(
                currentConversationId = conversationId,
                messages = state.messages + userMessage,
                input = "",
                isGenerating = true,
                error = null,
                speechError = null,
                conversationError = false,
            )
        }
        val requestMessages = _uiState.value.messages

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val thisJob = coroutineContext[Job]
            try {
                chatRepository.saveMessage(
                    conversationId = conversationId,
                    message = userMessage,
                )
                val reply = chatRepository.generateReply(requestMessages)
                val assistantMessage = ChatMessage(
                    id = UUID.randomUUID().toString(),
                    role = ChatRole.ASSISTANT,
                    content = reply,
                )
                chatRepository.saveMessage(
                    conversationId = conversationId,
                    message = assistantMessage,
                )
                _uiState.update { state ->
                    if (state.messages.none { it.id == userMessage.id }) {
                        state
                    } else {
                        state.copy(
                            messages = state.messages + assistantMessage,
                            isGenerating = false,
                            error = null,
                        )
                    }
                }
                val updatedState = _uiState.value
                if (
                    autoSpeakEnabled &&
                    isChatScreenVisible &&
                    updatedState.messages.any { it.id == assistantMessage.id } &&
                    !updatedState.isListening &&
                    !updatedState.showConversationList
                ) {
                    speechSpeaker.speak(assistantMessage.content)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: AiException) {
                _uiState.update { state ->
                    if (state.messages.none { it.id == userMessage.id }) {
                        state
                    } else {
                        state.copy(
                            isGenerating = false,
                            error = error.error,
                        )
                    }
                }
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state.messages.none { it.id == userMessage.id }) {
                        state
                    } else {
                        state.copy(
                            isGenerating = false,
                            error = AiError(AiErrorKind.UNKNOWN),
                        )
                    }
                }
            } finally {
                if (generationJob === thisJob) {
                    generationJob = null
                }
            }
        }
        generationJob = job
        job.start()
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _uiState.update { it.copy(isGenerating = false) }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun startNewConversation() {
        cancelVoiceInput()
        speechSpeaker.stop()
        generationJob?.cancel()
        generationJob = null
        historyLoadJob?.cancel()
        historyLoadJob = null
        conversationCreationJob?.cancel()
        conversationListJob?.cancel()
        conversationListJob = null

        val conversationId = UUID.randomUUID().toString()
        _uiState.update { state ->
            ChatUiState(
                selectedEngine = state.selectedEngine,
                isSelectedEngineAvailable = state.isSelectedEngineAvailable,
                currentConversationId = conversationId,
                isLoadingHistory = false,
                conversations = state.conversations,
            )
        }

        conversationCreationJob = viewModelScope.launch {
            try {
                chatRepository.createConversation(conversationId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (_uiState.value.currentConversationId == conversationId) {
                    _uiState.update {
                        it.copy(error = AiError(AiErrorKind.UNKNOWN))
                    }
                }
            }
        }
    }

    override fun onCleared() {
        voiceRecognizer.destroy()
        speechSpeaker.destroy()
        super.onCleared()
    }
}
