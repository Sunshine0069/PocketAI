package com.example.pocketai.data.repository

import com.example.pocketai.data.engine.AiEngineProvider
import com.example.pocketai.data.local.ChatDao
import com.example.pocketai.data.local.entity.ConversationEntity
import com.example.pocketai.data.local.toEntity
import com.example.pocketai.data.local.toModel
import com.example.pocketai.data.local.toSummary
import com.example.pocketai.domain.chat.MemoryContext
import com.example.pocketai.domain.chat.PromptBuilder
import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.domain.repository.ChatRepository
import com.example.pocketai.domain.repository.SettingsRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.Conversation
import com.example.pocketai.model.ConversationSummary
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

class ChatRepositoryImpl(
    private val chatDao: ChatDao,
    private val settingsRepository: SettingsRepository,
    private val engineProvider: AiEngineProvider,
    private val promptBuilder: PromptBuilder = PromptBuilder(),
    private val memories: MemoryRepository? = null,
    private val allowFallback: () -> Boolean = { false },
    private val onlineReply: (suspend (List<ChatMessage>, suspend (List<ChatMessage>) -> String) -> String?)? = null,
) : ChatRepository {
    private val localPromptBuilder = PromptBuilder(
        maxMessages = LOCAL_MAX_MESSAGES,
        maxCharacters = LOCAL_MAX_CHARACTERS,
    )

    override suspend fun getConversations(): List<ConversationSummary> {
        return chatDao.getConversations().map { it.toSummary() }
    }

    override suspend fun getLatestConversation(): Conversation? {
        val conversation = chatDao.getLatestConversation() ?: return null
        val messages = chatDao.getMessages(conversation.id).map { it.toModel() }
        return conversation.toModel(messages)
    }

    override suspend fun getConversation(conversationId: String): Conversation? {
        val conversation = chatDao.getConversation(conversationId) ?: return null
        val messages = chatDao.getMessages(conversation.id).map { it.toModel() }
        return conversation.toModel(messages)
    }

    override suspend fun deleteConversation(conversationId: String) {
        chatDao.deleteConversation(conversationId)
    }

    override suspend fun createConversation(conversationId: String) {
        val now = System.currentTimeMillis()
        chatDao.insertConversation(
            ConversationEntity(
                id = conversationId,
                title = "",
                createdAtMillis = now,
                updatedAtMillis = now,
            ),
        )
    }

    override suspend fun saveMessage(conversationId: String, message: ChatMessage) {
        val title = if (message.role == ChatRole.USER) {
            message.content.trim().take(MAX_TITLE_LENGTH)
        } else {
            ""
        }
        chatDao.saveMessage(message.toEntity(conversationId), title)
    }

    override suspend fun generateReply(messages: List<ChatMessage>): String =
        toolReply(messages, null) ?: withPrompt(messages) { engine, prompt -> engine.generate(prompt) }

    private suspend fun toolReply(messages: List<ChatMessage>, requested: AiEngineType?): String? {
        val last = messages.lastOrNull() ?: return null
        if (last.role != ChatRole.USER || onlineReply == null) return null
        val selected = settingsRepository.settings.first().selectedEngine
        if (requested != null && selected != requested) throw AiException(AiError(AiErrorKind.ENGINE_UNAVAILABLE))
        return onlineReply.invoke(messages) { prompt ->
            if (settingsRepository.settings.first().selectedEngine != selected) {
                throw AiException(AiError(AiErrorKind.ENGINE_UNAVAILABLE))
            }
            engineProvider.getEngine(selected).generate(prompt)
        }
    }

    override fun streamReply(
        messages: List<ChatMessage>,
        requestedEngine: AiEngineType,
    ): Flow<String> = flow {
        toolReply(messages, requestedEngine)?.let {
            emit(it)
            return@flow
        }
        withPrompt(messages) { engine, prompt ->
            // Never redirect a pending local request to a newly selected cloud engine.
            if (engine.type != requestedEngine) throw AiException(AiError(AiErrorKind.ENGINE_UNAVAILABLE))
            var started = false
            try {
                engine.stream(prompt).collect {
                    started = true
                    emit(it)
                }
            } catch (failure: AiException) {
                if (!canRetryLocally(requestedEngine, started, failure.error.kind) || !allowFallback() ||
                    settingsRepository.settings.first().selectedEngine != AiEngineType.REMOTE
                ) throw failure
                // Rebuild locally without reusing a cloud prompt or forwarding local data.
                val local = engineProvider.getEngine(AiEngineType.LOCAL)
                var firstChunk = true
                local.stream(localPromptBuilder.build(messages)).collect { chunk ->
                    if (firstChunk && chunk.isNotBlank()) {
                        emit("（云端连接失败，本次由本地模型回答）\n\n")
                        firstChunk = false
                    }
                    emit(chunk)
                }
            }
        }
    }

    private suspend fun <T> withPrompt(
        messages: List<ChatMessage>,
        block: suspend (AiEngine, List<ChatMessage>) -> T,
    ): T {
        val selectedEngine = settingsRepository.settings.first().selectedEngine
        val builder = when (selectedEngine) {
            AiEngineType.LOCAL -> localPromptBuilder
            AiEngineType.REMOTE -> promptBuilder
        }
        val memory = try {
            memories?.memory?.first()
        } catch (_: IOException) {
            // A local read failure must never reuse a stale cloud permission.
            null
        }
        val input = if (memory == null) messages else {
            MemoryContext.attach(messages, memory, selectedEngine, builder.maxCharacters)
        }
        return block(engineProvider.getEngine(selectedEngine), builder.build(input))
    }

    internal companion object {
        fun canRetryLocally(engine: AiEngineType, started: Boolean, kind: AiErrorKind) =
            engine == AiEngineType.REMOTE && !started &&
                (kind == AiErrorKind.NETWORK || kind == AiErrorKind.TIMEOUT)

        const val MAX_TITLE_LENGTH = 30
        const val LOCAL_MAX_MESSAGES = 10
        const val LOCAL_MAX_CHARACTERS = 800
    }
}
