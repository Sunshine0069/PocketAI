package com.example.pocketai.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.R
import com.example.pocketai.data.voice.InterruptionMonitor
import com.example.pocketai.data.voice.OpeningBuffer
import com.example.pocketai.data.voice.VoiceAudioController
import com.example.pocketai.data.voice.VoiceInputEvent
import com.example.pocketai.data.voice.VoiceRecognizer
import com.example.pocketai.domain.chat.ReplyPlan
import com.example.pocketai.domain.chat.VoiceConversation
import com.example.pocketai.domain.chat.HumIntent
import com.example.pocketai.domain.chat.SongRequest
import com.example.pocketai.domain.chat.HumComposer
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.example.pocketai.data.repository.Library
import com.example.pocketai.domain.tools.PhoneCommands
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.VoiceInputError
import com.example.pocketai.model.VoiceOutput
import com.example.pocketai.model.VoiceOutputError
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as PocketAiApplication).container
    private val settingsRepository = container.settingsRepository
    private val chatRepository = container.chatRepository
    private val engineAvailability = container.engineAvailability
    private val voiceRecognizer: VoiceRecognizer = container.createVoiceRecognizer()
    private val speechSpeaker = container.createReplySpeaker()
    private val composer = HumComposer()
    private val songLibrary = container.songBook.library.stateIn(viewModelScope, SharingStarted.Eagerly, Library())
    private var activeSpeech: StreamingSpeech? = null
    private var generationJob: Job? = null
    private var activeReply: StreamingReply? = null
    private var historyLoadJob: Job? = null
    private var conversationCreationJob: Job? = null
    private var conversationListJob: Job? = null
    private var conversationDeleteJob: Job? = null
    private var voiceBaseInput: String = ""
    private var pendingVoiceInput: Job? = null
    private var cloudBaseUrl: String? = null
    private var isChatScreenVisible: Boolean = false
    private val audio = VoiceAudioController(application) { endVoiceChat(muted = true) }
    internal val voiceAudio = audio.state
    private val interruptions = InterruptionMonitor(application)
    private var lookupCue = ""
    private var voiceJob: Job? = null
    private var turnRecognizer: VoiceRecognizer? = null
    internal fun listeningLevel(): Float = turnRecognizer?.inputLevel ?: 0f
    private val voiceSession = VoiceSession(
        listen = { partial ->
            voiceAudio.first { !it.switching }
            interruptions.awaitRelease()
            container.wakeWordEngine.awaitRelease()
            val recognizer = container.createVoiceRecognizer()
            turnRecognizer = recognizer
            try {
                recognizer.recognizeOnce(partial)
            } finally {
                if (turnRecognizer === recognizer) turnRecognizer = null
            }
        },
        reply = ::sendVoiceQuestion,
        handsFree = { voiceAudio.value.interruptEnabled },
        playbackDelay = {
            when {
                voiceAudio.value.current?.headset == true -> 150L
                else -> 450L
            }
        },
        awaitPlayback = {
            val result = activeSpeech?.await()
            audio.releaseFocus()
            result
        },
    )
    internal val voiceState = voiceSession.state
    internal val speechLevel = speechSpeaker.level

    private val _uiState = MutableStateFlow(ChatUiState(isLoadingHistory = true, isSelectedEngineAvailable = false))
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        observeSettings()
        observeVoiceEvents()
        observeInterruptions()
        loadLatestConversation()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            try {
                combine(
                    settingsRepository.settings,
                    engineAvailability.availableEngines,
                ) { settings, availableEngines ->
                    settings to (settings.selectedEngine in availableEngines)
                }
                    .distinctUntilChanged()
                    .collect { (settings, engineAvailable) ->
                        if (_uiState.value.selectedEngine == AiEngineType.LOCAL &&
                            settings.selectedEngine == AiEngineType.REMOTE
                        ) {
                            container.releaseLocalEngine()
                        }
                        val changed = cloudBaseUrl != settings.baseUrl ||
                            settings.selectedEngine != _uiState.value.selectedEngine
                        if (changed && voiceJob?.isActive == true) endVoiceChat()
                        if (_uiState.value.autoSpeak && !settings.autoSpeak && voiceJob == null) stopSpeaking()
                        cloudBaseUrl = settings.baseUrl
                        _uiState.update {
                            it.copy(
                                selectedEngine = settings.selectedEngine,
                                autoSpeak = settings.autoSpeak,
                                isSelectedEngineAvailable = engineAvailable,
                                cloudSessionId = if (changed) null else it.cloudSessionId,
                                pendingCloudAction = if (changed) null else it.pendingCloudAction,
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

    internal var lastSavedConversationId: String? = null
        private set

    internal fun refreshFloatingConversation(id: String) {
        val state = _uiState.value
        if (state.isGenerating || state.isLoadingHistory || state.deletingConversationId != null ||
            (state.currentConversationId != id && (state.currentConversationId != null || state.input.isNotBlank()))
        ) return
        _uiState.update { it.copy(isLoadingHistory = true) }
        historyLoadJob = viewModelScope.launch {
            try {
                val saved = chatRepository.getConversation(id)
                _uiState.update {
                    if (saved == null || it.messages == saved.messages) it.copy(isLoadingHistory = false)
                    else it.copy(isLoadingHistory = false, currentConversationId = id,
                        messages = saved.messages, cloudSessionId = null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoadingHistory = false, error = AiError(AiErrorKind.UNKNOWN)) }
            }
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
        stopSpeaking()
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
        stopSpeaking()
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
                cloudSessionId = null,
                messages = emptyList(),
                pendingReply = null,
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
                if (_uiState.value.currentConversationId == conversationId) {
                    cancelVoiceInput()
                    stopSpeaking()
                    generationJob?.cancel()
                    generationJob = null
                    conversationCreationJob?.cancel()
                    conversationCreationJob = null
                    _uiState.update { it.copy(isGenerating = false) }
                }
                chatRepository.deleteConversation(conversationId)
                val deletedCurrent = _uiState.value.currentConversationId == conversationId
                val conversations = chatRepository.getConversations()
                if (deletedCurrent) {
                    val latest = chatRepository.getLatestConversation()
                    _uiState.update {
                        it.copy(
                            conversations = conversations,
                            deletingConversationId = null,
                            currentConversationId = latest?.id,
                            cloudSessionId = null,
                            messages = latest?.messages.orEmpty(),
                            pendingReply = null,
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

    internal fun attachVoiceAudio() = audio.attach()

    internal fun detachVoiceAudio() {
        endVoiceChat()
        audio.detach()
    }

    internal fun selectVoiceOutput(output: VoiceOutput) = audio.select(output)

    internal fun setVoiceInterruption(enabled: Boolean, keepOpening: Boolean) {
        if (!enabled && (voiceState.value.capturing || voiceState.value.recognizingOpening)) {
            endVoiceChat(muted = true)
        }
        audio.setInterruption(enabled, keepOpening)
    }

    private fun observeInterruptions() {
        viewModelScope.launch {
            combine(voiceState, voiceAudio) { voice, devices ->
                devices.monitorOutput(voice.canInterrupt())
                    ?.let { it to devices.keepOpening }
            }.distinctUntilChanged().collectLatest { route ->
                if (route != null) monitorTurn(route.first, route.second)
            }
        }
    }

    private fun VoiceState.canInterrupt(): Boolean =
        !awaitingConsent && (stage == VoiceStage.Speaking || stage == VoiceStage.Thinking || capturing) &&
            ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    private suspend fun monitorTurn(output: VoiceOutput, keep: Boolean) {
        val buffer = if (keep) OpeningBuffer() else null
        var pending: Job? = null
        var spoken = ""
        try {
            val failure = interruptions.waitForSpeech(output, buffer) {
                val state = voiceState.value
                if (voiceAudio.value.monitorOutput(state.canInterrupt()) != output ||
                    !voiceAudio.value.keepOpening || voiceJob == null
                ) return@waitForSpeech false
                spoken = when {
                    state.greeting -> getApplication<Application>().getString(R.string.voice_chat_greeting)
                    else -> lookupCue + (_uiState.value.pendingReply?.content ?: state.answer)
                }
                pending = interruptReply()
                voiceSession.captureOpening()
                true
            }
            val state = voiceState.value
            if (voiceAudio.value.monitorOutput(state.canInterrupt()) != output) return
            when {
                failure != null -> audio.detectionFailed(failure)
                buffer == null -> finishVoiceTurn()
                state.capturing -> {
                    val pcm = if (buffer.full) null else buffer.snapshot()
                    launchVoiceLoop(opening = {
                        try {
                            val result = pcm?.let { container.createVoiceRecognizer().recognizeOpening(it) }
                            pending?.join()
                            when {
                                result == null -> {
                                    if (pcm != null) audio.setInterruption(enabled = true, keepOpening = false)
                                    null
                                }
                                result is VoiceInputEvent.FinalResult ->
                                    result.takeIf { VoiceConversation.shouldSend(it.text, spoken) }
                                result is VoiceInputEvent.Error && result.error == VoiceInputError.NO_MATCH -> null
                                else -> result
                            }
                        } finally {
                            pcm?.fill(0)
                        }
                    })
                }
            }
        } finally {
            buffer?.clear()
            // A device change or recorder failure mid-utterance must never submit a fragment.
            if (voiceState.value.capturing && voiceJob == null) endVoiceChat(muted = true)
        }
    }

    internal fun takeVoiceMicRequest() = voiceSession.takeMicRequest()

    internal fun startVoiceChat(greet: Boolean = false) {
        val chat = _uiState.value
        if (voiceJob?.isActive == true || chat.isGenerating || chat.isLoadingHistory ||
            chat.isListening || chat.showConversationList || chat.deletingConversationId != null
        ) return
        _uiState.update { it.copy(error = null, speechError = null, voiceError = null) }
        if (audio.begin()) launchVoiceLoop(greet = greet)
    }

    private fun launchVoiceLoop(
        greet: Boolean = false,
        interrupted: Boolean = false,
        pending: Job? = null,
        opening: (suspend () -> VoiceInputEvent?)? = null,
    ) {
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                when {
                    greet -> voiceSession.enter(
                        canListen = {
                            ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED
                        },
                        play = {
                            voiceAudio.first { !it.switching }
                            val focus = audio.acquireFocus()
                            if (focus == null) VoiceOutputError.SYNTHESIS_FAILED else try {
                                val text = getApplication<Application>().getString(R.string.voice_chat_greeting)
                                speechSpeaker.greet(text, voiceSession::playbackStarted)
                            } finally {
                                audio.releaseFocus(focus)
                            }
                        },
                    )
                    interrupted -> voiceSession.resumeAfterInterrupt { pending?.join() }
                    else -> voiceSession.run(opening = opening)
                }
            } finally {
                if (voiceJob === coroutineContext[Job]) {
                    voiceJob = null
                    audio.end()
                }
            }
        }
        voiceJob = job
        job.start()
    }

    private fun interruptReply(): Job? {
        val pending = generationJob
        val previous = voiceJob
        voiceJob = null
        previous?.cancel()
        stopGeneration()
        audio.releaseFocus()
        return pending
    }

    internal fun finishVoiceTurn() {
        val state = voiceState.value
        if (state.greeting) return voiceSession.skipGreeting()
        when (state.stage) {
            VoiceStage.Listening -> if (state.capturing) interruptions.finishOpening() else turnRecognizer?.stopListening()
            VoiceStage.Thinking, VoiceStage.Speaking -> {
                if (voiceJob != null) launchVoiceLoop(interrupted = true, pending = interruptReply())
            }
            else -> Unit
        }
    }

    internal fun decideVoiceConsent(allow: Boolean) = voiceSession.decideCloudConsent(allow)

    internal fun endVoiceChat(muted: Boolean = false) {
        val owner = voiceJob
        voiceJob = null
        if (owner?.isActive == true) {
            owner.cancel()
            stopGeneration()
        }
        voiceSession.reset(muted)
        speechSpeaker.release()
        audio.end()
    }

    private val pendingPhone = PhoneRequests()
    internal val phoneCommand = pendingPhone.state

    private fun offerPhoneCommand(text: String, voice: Boolean = false): Boolean {
        val action = PhoneCommands.parse(text) ?: return false
        stopSpeaking()
        pendingPhone.offer(PhoneRequest(action, voice))
        return true
    }

    internal fun dismissPhoneCommand() {
        pendingPhone.clear()
    }

    internal fun takePhoneCommand(request: PhoneRequest): Boolean {
        if (!pendingPhone.take(request)) return false
        if (request.voice) return true
        _uiState.update { state ->
            if (PhoneCommands.parse(state.input) == request.action) state.copy(input = "") else state
        }
        return true
    }

    private suspend fun sendVoiceQuestion(question: String): String? {
        if (offerPhoneCommand(question, voice = true)) return null
        val before = _uiState.value
        val singing = HumIntent.parse(question, before.lastWasSong) != null || SongRequest.parse(question, songLibrary.value.tracks) != null
        val confirmed = !singing && before.needsCloudConsent
        if (confirmed && !voiceSession.requestCloudConsent()) return null
        // The voice question never replaces a typed draft, including while consent is pending.
        val current = _uiState.value
        if (current.currentConversationId != before.currentConversationId ||
            current.selectedEngine != before.selectedEngine || current.isGenerating ||
            current.isLoadingHistory || current.isListening || current.showConversationList ||
            current.deletingConversationId != null || (current.needsCloudConsent && !confirmed && !singing)
        ) return null
        voiceAudio.first { !it.switching }
        if (audio.acquireFocus() == null) return null
        requestReply(repeatLast = false, confirmed = confirmed, voiceText = question)
        generationJob?.join()
        val result = _uiState.value
        result.error?.let { throw AiException(it) }
        return result.messages.lastOrNull()?.takeIf {
            it.role == ChatRole.ASSISTANT && it.id != before.messages.lastOrNull()?.id
        }?.content
    }

    internal suspend fun watchHomeWake(onStatus: (HomeWakeStatus) -> Unit, onDetected: () -> Unit) {
        monitorHomeWake(
            enabled = container.wakeWordPreferences.enabled,
            chat = uiState,
            listen = { ready -> container.wakeWordEngine.listen(Long.MAX_VALUE, ready) },
            onStatus = onStatus,
            onDetected = onDetected,
        )
    }

    fun startVoiceInput() {
        val state = _uiState.value
        if (state.isListening || state.isGenerating || state.isLoadingHistory) {
            return
        }
        stopSpeaking()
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
        // isListening cancels home detection. Wait for AudioRecord.release() before handoff.
        pendingVoiceInput = viewModelScope.launch {
            container.wakeWordEngine.awaitRelease()
            if (_uiState.value.isListening && isChatScreenVisible) voiceRecognizer.startListening()
        }
    }

    fun stopVoiceInput() {
        if (pendingVoiceInput?.isActive == true) {
            cancelVoiceInput()
            return
        }
        if (_uiState.value.isListening) {
            voiceRecognizer.stopListening()
        }
    }

    fun cancelVoiceInput() {
        if (!_uiState.value.isListening) {
            return
        }
        pendingVoiceInput?.cancel()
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
        activeSpeech?.cancel()
        activeSpeech = null
        _uiState.update { it.copy(hasPlayback = false) }
        speechSpeaker.stop()
    }

    fun onChatScreenVisible() {
        isChatScreenVisible = true
    }

    fun onChatScreenHidden() {
        isChatScreenVisible = false
        stopSpeaking()
        cancelVoiceInput()
        speechSpeaker.release()
    }

    fun sendMessage() = requestReply(repeatLast = false)

    fun repeatLastReply() = requestReply(repeatLast = true)

    fun dismissCloudRequest() {
        _uiState.update { it.copy(pendingCloudAction = null) }
    }

    fun confirmCloudRequest() {
        val action = _uiState.value.pendingCloudAction ?: return
        dismissCloudRequest()
        requestReply(repeatLast = action == CloudAction.REPEAT, confirmed = true)
    }

    fun startNewChatWithDraft() {
        val input = _uiState.value.input
        startNewConversation()
        onInputChange(input)
    }

    private fun requestReply(repeatLast: Boolean, confirmed: Boolean = false, voiceText: String? = null) {
        val currentState = _uiState.value
        val question = voiceText ?: currentState.input
        if (
            (!repeatLast && question.isBlank()) ||
            currentState.deletingConversationId != null ||
            currentState.isGenerating ||
            currentState.isLoadingHistory ||
            currentState.isListening ||
            currentState.showConversationList
        ) {
            return
        }
        if (!repeatLast && voiceText == null && offerPhoneCommand(question)) return
        val requestedText = if (repeatLast) {
            ReplyPlan.repeatLast(currentState.messages)?.question?.content ?: return
        } else question
        val library = songLibrary.value
        val named = SongRequest.parse(requestedText, library.tracks)
        val style = if (named == null) HumIntent.parse(requestedText, currentState.lastWasSong) else null
        val accompaniment = when {
            "清唱" in requestedText -> false
            "带伴奏" in requestedText || "加伴奏" in requestedText -> true
            else -> library.accompaniment
        }
        val music = style != null || named != null
        if (!music && !currentState.isSelectedEngineAvailable) {
            _uiState.update {
                it.copy(error = AiError(AiErrorKind.ENGINE_UNAVAILABLE))
            }
            return
        }
        if (!music && currentState.needsCloudConsent && !confirmed) {
            val action = if (repeatLast) CloudAction.REPEAT else CloudAction.SEND
            _uiState.update { it.copy(pendingCloudAction = action) }
            return
        }
        stopSpeaking()

        val conversationId = currentState.currentConversationId
            ?: UUID.randomUUID().toString()
        val plan = if (repeatLast) {
            ReplyPlan.repeatLast(currentState.messages) ?: return
        } else {
            ReplyPlan.send(
                currentState.messages,
                ChatMessage(UUID.randomUUID().toString(), ChatRole.USER, question.trim()),
            )
        }
        val userMessage = plan.question
        val song = style?.let {
            composer.next(
                it,
                improvise = requestedText.contains("即兴") || requestedText.contains("随机"),
                encore = currentState.lastWasSong && requestedText.trim().trimEnd('。', '！', '？') in
                    listOf("再来一首", "再来一个", "换一首", "再来一段", "再唱一首"),
            )
        }
        _uiState.update { state ->
            state.copy(
                currentConversationId = conversationId,
                cloudSessionId = if (music) state.cloudSessionId else
                    conversationId.takeIf { currentState.selectedEngine == AiEngineType.REMOTE },
                messages = if (repeatLast) state.messages else plan.prompt,
                pendingReply = null,
                input = if (repeatLast || voiceText != null) state.input else "",
                isGenerating = true,
                error = null,
                speechError = null,
                conversationError = false,
            )
        }
        val requestMessages = if (voiceText != null) {
            VoiceConversation.prompt(plan.prompt)
        } else VoiceConversation.textPrompt(plan.prompt)
        val reply = StreamingReply()
        activeReply = reply
        val voiceTurn = voiceText != null
        val introduce = currentState.shouldSpeak(voiceTurn, isChatScreenVisible)
        val speech = if (introduce || ((song != null || named?.verse != null) && isChatScreenVisible)) {
            StreamingSpeech(
                scope = viewModelScope,
                quickStart = voiceTurn,
                play = { phrases ->
                    val started = { if (voiceTurn) voiceSession.playbackStarted() }
                    val verse = named?.verse
                    if (verse != null) {
                        phrases.collect { }
                        speechSpeaker.sing(verse, accompaniment, getApplication<Application>().cacheDir, voiceTurn, started)
                    } else if (song != null) {
                        // Wait for a committed reply. Do not read the caption as regular TTS.
                        phrases.collect { }
                        speechSpeaker.hum(song, getApplication<Application>().assets, voiceTurn, introduce, started)
                    } else speechSpeaker.playStream(phrases, conversation = voiceTurn, onStart = started)
                },
                onFailure = { failure ->
                    if (!voiceTurn) _uiState.update { it.copy(speechError = failure) }
                },
            )
        } else null
        activeSpeech = speech
        if (speech != null && !voiceTurn) {
            _uiState.update { it.copy(hasPlayback = true) }
            viewModelScope.launch {
                try {
                    speech.await()
                } finally {
                    if (activeSpeech === speech) {
                        activeSpeech = null
                        _uiState.update { it.copy(hasPlayback = false) }
                    }
                }
            }
        }

        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val thisJob = coroutineContext[Job]
            var saved = false
            var cueJob: Job? = null
            lookupCue = ""
            try {
                if (plan.previous == null) {
                    // Upsert the same question ID, including after a failed first write.
                    chatRepository.saveMessage(conversationId, userMessage)
                    lastSavedConversationId = conversationId
                }
                val replyId = UUID.randomUUID().toString()
                val caption = named?.let { request ->
                    request.verse?.let { request.caption + "\n\n" + it.lyrics } ?: request.caption
                } ?: song?.caption
                val deltas = if (caption != null) flowOf(caption)
                    else chatRepository.streamReply(requestMessages, currentState.selectedEngine)
                if (!music && voiceTurn && speech != null) {
                    cueJob = launch {
                        container.onlineRepository.lookingUp.first { it }
                        kotlinx.coroutines.delay(850L)
                        if (generationJob === thisJob && container.onlineRepository.lookingUp.value && !reply.stopped) {
                            lookupCue = getApplication<Application>().getString(R.string.voice_lookup_cue)
                            speech.publish(lookupCue)
                        }
                    }
                }
                val content = reply.collect(deltas) { text ->
                    cueJob?.cancel()
                    if (generationJob === thisJob && _uiState.value.currentConversationId == conversationId) {
                        if (!reply.stopped) {
                            val spoken = if (voiceTurn) text.substringBefore("\n\n**信息来源**") else text
                            speech?.publish(lookupCue + spoken)
                        }
                        val draft = ChatMessage(replyId, ChatRole.ASSISTANT, text)
                        _uiState.update { it.copy(pendingReply = draft) }
                    }
                }
                if (generationJob !== thisJob || _uiState.value.currentConversationId != conversationId) {
                    return@launch
                }
                if (content == null) {
                    _uiState.update { it.copy(isGenerating = false, pendingReply = null) }
                    return@launch
                }
                val assistantMessage = plan.answer(replyId, content, reply.stopped)
                if (assistantMessage == null) {
                    _uiState.update { it.copy(isGenerating = false) }
                    return@launch
                }
                chatRepository.saveMessage(
                    conversationId = conversationId,
                    message = assistantMessage,
                )
                _uiState.update { state ->
                    if (state.messages.none { it.id == userMessage.id }) {
                        state
                    } else {
                        state.copy(
                            messages = plan.prompt + assistantMessage,
                            pendingReply = null,
                            isGenerating = false,
                            error = null,
                        )
                    }
                }
                saved = !reply.stopped && _uiState.value.messages.any { it.id == assistantMessage.id }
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
                // Only normal completion flushes the unfinished final sentence.
                cueJob?.cancel()
                if (saved) speech?.finish() else speech?.cancel()
                if (activeReply === reply) activeReply = null
                if (generationJob === thisJob) {
                    generationJob = null
                }
            }
        }
        generationJob = job
        job.start()
    }

    fun stopGeneration() {
        stopSpeaking()
        activeReply?.stop()
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun startNewConversation() {
        cancelVoiceInput()
        stopSpeaking()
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
                autoSpeak = state.autoSpeak,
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
        voiceJob?.cancel()
        activeSpeech?.cancel()
        voiceRecognizer.destroy()
        speechSpeaker.destroy()
        audio.detach()
        super.onCleared()
    }
}
