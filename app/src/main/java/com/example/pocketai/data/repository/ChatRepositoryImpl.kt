package com.example.pocketai.data.repository

import com.example.pocketai.data.engine.AiEngineProvider
import com.example.pocketai.data.local.ChatDao
import com.example.pocketai.data.local.entity.ConversationEntity
import com.example.pocketai.data.local.toEntity
import com.example.pocketai.data.local.toModel
import com.example.pocketai.data.local.toSummary
import com.example.pocketai.domain.chat.PromptBuilder
import com.example.pocketai.domain.repository.ChatRepository
import com.example.pocketai.domain.repository.SettingsRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.Conversation
import com.example.pocketai.model.ConversationSummary
import kotlinx.coroutines.flow.first

class ChatRepositoryImpl(
    private val chatDao: ChatDao,
    private val settingsRepository: SettingsRepository,
    private val engineProvider: AiEngineProvider,
    private val promptBuilder: PromptBuilder = PromptBuilder(),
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

    override suspend fun saveMessage(
        conversationId: String,
        message: ChatMessage,
    ) {
        chatDao.insertConversation(
            ConversationEntity(
                id = conversationId,
                title = "",
                createdAtMillis = message.createdAtMillis,
                updatedAtMillis = message.createdAtMillis,
            ),
        )
        chatDao.insertMessage(message.toEntity(conversationId))

        val title = if (message.role == ChatRole.USER) {
            message.content.trim().take(MAX_TITLE_LENGTH)
        } else {
            ""
        }
        chatDao.touchConversation(
            conversationId = conversationId,
            updatedAtMillis = message.createdAtMillis,
            title = title,
        )
    }

    override suspend fun generateReply(messages: List<ChatMessage>): String {
        val selectedEngine = settingsRepository.settings.first().selectedEngine
        val promptMessages = when (selectedEngine) {
            AiEngineType.LOCAL -> localPromptBuilder.build(messages)
            AiEngineType.REMOTE -> promptBuilder.build(messages)
        }
        return engineProvider.getEngine(selectedEngine).generate(promptMessages)
    }

    private companion object {
        const val MAX_TITLE_LENGTH = 30
        const val LOCAL_MAX_MESSAGES = 10
        const val LOCAL_MAX_CHARACTERS = 800
    }
}
