package com.example.pocketai.data.repository

import com.example.pocketai.data.engine.AiEngineProvider
import com.example.pocketai.data.local.ChatDao
import com.example.pocketai.data.local.entity.ChatMessageEntity
import com.example.pocketai.data.local.entity.ConversationEntity
import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.domain.repository.SettingsRepository
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AppSettings
import com.example.pocketai.model.MemoryField
import java.io.File
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRepositoryImplTest {
    private val dao = FakeChatDao()

    @Test fun cloudTimeoutCanUseInstalledEngineForOneTurn() = runBlocking {
        val remote = object : AiEngine {
            override val type = AiEngineType.REMOTE
            override suspend fun generate(messages: List<ChatMessage>): String =
                throw AiException(com.example.pocketai.model.AiError(AiErrorKind.TIMEOUT))
        }
        val local = object : AiEngine {
            override val type = AiEngineType.LOCAL
            override suspend fun generate(messages: List<ChatMessage>) = "本机回答"
        }
        val repo = ChatRepositoryImpl(dao, FakeSettingsRepository(),
            AiEngineProvider(mapOf(remote.type to remote, local.type to local)), allowFallback = { true })
        val answer = repo.streamReply(listOf(ChatMessage("q", ChatRole.USER, "你好")), remote.type).toList()
        assertEquals("本机回答", answer.last())
        assertTrue(answer.first().contains("本地模型"))
    }

    @Test
    fun toolsUseCurrentQuestionAndRespectEngineChanges() = runBlocking {
        val inputs = mutableListOf<String>()
        val chat = ChatRepositoryImpl(dao, FakeSettingsRepository(), AiEngineProvider(emptyMap()),
            onlineReply = { history, _ -> inputs.add(history.last().content); "天气结果" })
        val messages = listOf(
            ChatMessage("1", ChatRole.SYSTEM, "语音提示"),
            ChatMessage("2", ChatRole.USER, "历史记录"),
            ChatMessage("3", ChatRole.USER, "北京天气"),
        )
        assertEquals(listOf("天气结果"), chat.streamReply(messages, AiEngineType.REMOTE).toList())
        val changed = runCatching { chat.streamReply(messages, AiEngineType.LOCAL).toList() }
        assertTrue(changed.exceptionOrNull() is AiException)
        assertEquals(listOf("北京天气"), inputs)
    }

    private val repository = ChatRepositoryImpl(
        chatDao = dao,
        settingsRepository = FakeSettingsRepository(),
        engineProvider = AiEngineProvider(emptyMap()),
    )

    @Test
    fun getConversations_returnsSummariesOrderedByUpdatedAtDescending() = runBlocking {
        dao.conversations += listOf(
            ConversationEntity("old", "旧对话", 1L, 10L),
            ConversationEntity("new", "新对话标题", 2L, 20L),
        )

        val summaries = repository.getConversations()

        assertEquals(listOf("new", "old"), summaries.map { it.id })
        assertEquals("新对话标题", summaries.first().title)
    }

    @Test
    fun getConversation_loadsMessagesForSelectedConversation() = runBlocking {
        dao.conversations += ConversationEntity("c1", "Kotlin", 1L, 5L)
        dao.messages += ChatMessageEntity("m1", "c1", "USER", "你好", 1L)
        dao.messages += ChatMessageEntity("m2", "c1", "ASSISTANT", "你好！", 2L)
        dao.messages += ChatMessageEntity("m3", "c2", "USER", "其他", 3L)

        val conversation = repository.getConversation("c1")

        assertEquals("Kotlin", conversation?.title)
        assertEquals(listOf("你好", "你好！"), conversation?.messages?.map { it.content })
    }

    @Test
    fun deleteConversation_removesConversationAndItsMessages() = runBlocking {
        dao.conversations += listOf(
            ConversationEntity("c1", "A", 1L, 1L),
            ConversationEntity("c2", "B", 2L, 2L),
        )
        dao.messages += ChatMessageEntity("m1", "c1", "USER", "hi", 1L)
        dao.messages += ChatMessageEntity("m2", "c2", "USER", "hello", 2L)

        repository.deleteConversation("c1")

        assertNull(repository.getConversation("c1"))
        assertEquals(listOf("c2"), repository.getConversations().map { it.id })
        assertTrue(dao.messages.none { it.conversationId == "c1" })
    }

    @Test
    fun repeatedWritesKeepOneQuestionAndOneAnswer() = runBlocking {
        val question = ChatMessage("q", ChatRole.USER, "问题", 1L)
        val answer = ChatMessage("a", ChatRole.ASSISTANT, "初稿", 2L)
        repository.saveMessage("c", question)
        repository.saveMessage("c", question)
        repository.saveMessage("c", answer)
        repository.saveMessage("c", answer.copy(content = "新回答", createdAtMillis = 3L))
        assertEquals(listOf("问题", "新回答"), repository.getConversation("c")?.messages?.map { it.content })
        assertEquals("问题", repository.getConversations().single().title)
    }

    @Test
    fun pendingLocalRequestCannotUseRemoteEngineAfterSettingsChange() = runBlocking {
        val remote = object : AiEngine {
            override val type = AiEngineType.REMOTE
            override suspend fun generate(messages: List<ChatMessage>): String =
                error("Local content must not reach the remote engine")
        }
        val repo = ChatRepositoryImpl(
            dao, FakeSettingsRepository(), AiEngineProvider(mapOf(AiEngineType.REMOTE to remote)),
        )
        try {
            val prompt = listOf(ChatMessage("q", ChatRole.USER, "local"))
            repo.streamReply(prompt, AiEngineType.LOCAL).toList()
            error("Expected the changed engine to be rejected")
        } catch (error: AiException) {
            assertEquals(AiErrorKind.ENGINE_UNAVAILABLE, error.error.kind)
        }
    }

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun streamReadsFreshPermissionAndMemoryWithoutPersistingSystemMessages() = runBlocking {
        withMemoryFile(File(folder.root, "memory.preferences_pb")) { memory ->
            val remote = object : AiEngine {
                override val type = AiEngineType.REMOTE
                override suspend fun generate(messages: List<ChatMessage>) =
                    messages.singleOrNull { it.role == ChatRole.SYSTEM }?.content ?: "无记忆"
            }
            val repo = ChatRepositoryImpl(
                dao, FakeSettingsRepository(), AiEngineProvider(mapOf(remote.type to remote)), memories = memory,
            )
            val messages = listOf(ChatMessage("question", ChatRole.USER, "我叫什么？"))
            repo.saveMessage("chat", messages.single())
            val request = repo.streamReply(messages, remote.type)
            memory.save(MemoryField.NAME, "小林")
            memory.setEnabled(true)
            assertEquals("无记忆", request.toList().single())
            memory.setCloud(true)
            assertTrue(request.toList().single().contains("小林"))
            memory.save(MemoryField.NAME, "小李")
            assertTrue(repo.generateReply(messages).contains("小李"))
            memory.setCloud(false)
            assertEquals("无记忆", request.toList().single())
            memory.setCloud(true)
            memory.delete(MemoryField.NAME)
            assertEquals("无记忆", request.toList().single())
            assertEquals(messages, repo.getConversation("chat")?.messages)
        }
    }

    private class FakeChatDao : ChatDao {
        val conversations = mutableListOf<ConversationEntity>()
        val messages = mutableListOf<ChatMessageEntity>()

        override suspend fun insertConversation(conversation: ConversationEntity) {
            if (conversations.none { it.id == conversation.id }) {
                conversations += conversation
            }
        }

        override suspend fun getConversations(): List<ConversationEntity> {
            return conversations.sortedByDescending { it.updatedAtMillis }
        }

        override suspend fun getLatestConversation(): ConversationEntity? {
            return conversations.maxByOrNull { it.updatedAtMillis }
        }

        override suspend fun getConversation(conversationId: String): ConversationEntity? {
            return conversations.firstOrNull { it.id == conversationId }
        }

        override suspend fun deleteConversation(conversationId: String) {
            conversations.removeAll { it.id == conversationId }
            messages.removeAll { it.conversationId == conversationId }
        }

        override suspend fun touchConversation(
            conversationId: String,
            updatedAtMillis: Long,
            title: String,
        ) {
            val index = conversations.indexOfFirst { it.id == conversationId }
            if (index >= 0) {
                val existing = conversations[index]
                conversations[index] = existing.copy(
                    updatedAtMillis = updatedAtMillis,
                    title = if (existing.title.isEmpty()) title else existing.title,
                )
            }
        }

        override suspend fun insertMessage(message: ChatMessageEntity) {
            messages.removeAll { it.id == message.id }
            messages += message
        }

        override suspend fun getMessages(conversationId: String): List<ChatMessageEntity> {
            return messages
                .filter { it.conversationId == conversationId }
                .sortedWith(compareBy({ it.createdAtMillis }, { it.id }))
        }
    }

    private class FakeSettingsRepository : SettingsRepository {
        override val settings: Flow<AppSettings> = flowOf(AppSettings())

        override suspend fun saveSettings(
            baseUrl: String,
            modelName: String,
            selectedEngine: AiEngineType,
            autoSpeak: Boolean,
        ) = Unit

        override suspend fun saveApiKey(apiKey: String) = Unit

        override suspend fun readApiKey(): String? = null

        override suspend fun clearApiKey() = Unit
    }
}
