package com.example.pocketai.data.engine

import com.example.pocketai.domain.engine.AiEngine
import com.example.pocketai.domain.repository.LocalModelRepository
import com.example.pocketai.model.AiEngineType
import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.LocalModelState
import com.example.pocketai.model.LocalModelSpec
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.fold
import kotlinx.coroutines.flow.map

internal class LocalAiEngine(
    private val modelRepository: LocalModelRepository,
    private val engineCache: LocalEngineCache<Engine>,
) : AiEngine {
    override val type: AiEngineType = AiEngineType.LOCAL

    override fun isAvailable(): Boolean = modelRepository.installedModel() != null

    override fun availability(): Flow<Boolean> {
        return modelRepository.state.map { it is LocalModelState.Ready }
    }

    override suspend fun generate(messages: List<ChatMessage>): String =
        stream(messages).fold(StringBuilder()) { reply, delta -> reply.append(delta) }.toString().trim()

    override fun stream(messages: List<ChatMessage>): Flow<String> = flow {
        engineCache.withEngine(::installedModelPath) { runtime ->
            val spec = modelRepository.installedModel()?.spec
            emitAll(localReplyFlow {
                if (spec == LocalModelSpec.QWEN25_1_5B) Qwen25Session(messages, runtime)
                else LiteRtSession(messages, runtime)
            })
        }
    }.catch { error ->
        when (error) {
            is CancellationException, is AiException -> throw error
            is Exception, is OutOfMemoryError, is LinkageError ->
                throw AiException(AiError(AiErrorKind.LOCAL_MODEL_LOAD_FAILED), error)
            else -> throw error
        }
    }.flowOn(Dispatchers.IO)

    private fun installedModelPath(): String {
        val model = modelRepository.installedModel()
            ?: throw AiException(AiError(AiErrorKind.LOCAL_MODEL_NOT_INSTALLED))
        val file = File(model.filePath)
        if (!file.isFile || file.length() != model.sizeBytes) {
            throw AiException(AiError(AiErrorKind.LOCAL_MODEL_NOT_INSTALLED))
        }
        return file.absolutePath
    }

    private inner class LiteRtSession(
        private val messages: List<ChatMessage>,
        private val runtime: Engine,
    ) : LocalSession {
        private var conversation: Conversation? = null

        override suspend fun load(): Flow<String> {

            val systemInstruction = messages
                .filter { it.role == ChatRole.SYSTEM }
                .joinToString(separator = "\n\n") { it.content.trim() }
                .ifBlank { DEFAULT_SYSTEM_INSTRUCTION }
            val dialogue = messages.filter { it.role != ChatRole.SYSTEM }
            val latestMessage = dialogue.lastOrNull()
            if (latestMessage?.role != ChatRole.USER || latestMessage.content.isBlank()) {
                throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
            }
            val history = dialogue
                .dropLast(1)
                .mapNotNull { it.toLiteRtMessage() }

            currentCoroutineContext().ensureActive()
            val session = runtime.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(systemInstruction),
                    initialMessages = history,
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = 0.7,
                    ),
                    maxOutputToken = MAX_OUTPUT_TOKENS,
                    thinkingConfig = ThinkingConfig(enableThinking = false),
                ),
            )
            conversation = session
            return flow {
                currentCoroutineContext().ensureActive()
                session.sendMessageAsync(latestMessage.content).collect { emit(it.extractText()) }
            }
        }

        override fun cancel() {
            conversation?.cancelProcess()
        }

        override fun close() {
            conversation?.close()
        }
    }

    private fun ChatMessage.toLiteRtMessage(): Message? = when (role) {
        ChatRole.USER -> Message.user(content)
        ChatRole.ASSISTANT -> Message.model(content)
        ChatRole.SYSTEM -> null
    }

    private fun Message.extractText(): String {
        return contents.contents
            .filterIsInstance<Content.Text>()
            .joinToString(separator = "") { it.text }
    }

    companion object {
        fun createCache(cacheDir: File, preferGpu: () -> Boolean = { false }) = LocalEngineCache(
            create = { path ->
                if (!cacheDir.isDirectory && !cacheDir.mkdirs() && !cacheDir.isDirectory) {
                    throw AiException(AiError(AiErrorKind.LOCAL_MODEL_LOAD_FAILED))
                }
                fun load(gpu: Boolean): Engine {
                    val engine = Engine(EngineConfig(
                        modelPath = path,
                        backend = if (gpu) Backend.GPU() else Backend.CPU(),
                        cacheDir = cacheDir.absolutePath,
                    ))
                    try {
                        engine.initialize()
                        return engine
                    } catch (failure: Throwable) {
                        runCatching { engine.close() }
                        throw failure
                    }
                }
                // The 1.5B multi-prefill artifact can terminate the process on GPU
                // before Kotlin gets an exception. Select CPU before native init.
                if (File(path).name == LocalModelSpec.QWEN25_1_5B.fileName || !preferGpu()) load(false) else try {
                    load(true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    load(false)
                } catch (_: LinkageError) {
                    load(false)
                }
            },
            initialize = {},
        )

        const val MAX_OUTPUT_TOKENS = 256
        const val DEFAULT_SYSTEM_INSTRUCTION = "你是一个简洁、可靠的中文 AI 助手。"
    }
}

// Each collection owns one session, including cleanup if initialization fails halfway.
internal interface LocalSession : AutoCloseable {
    suspend fun load(): Flow<String>
    fun cancel()
}

internal fun localReplyFlow(createSession: () -> LocalSession): Flow<String> = flow {
    val session = createSession()
    try {
        val chunks = try {
            session.load()
        } catch (error: CancellationException) {
            throw error
        } catch (error: AiException) {
            throw error
        } catch (error: Exception) {
            throw AiException(AiError(AiErrorKind.LOCAL_MODEL_LOAD_FAILED), error)
        }

        var hasText = false
        chunks.collect { delta ->
            currentCoroutineContext().ensureActive()
            if (delta.isNotEmpty()) {
                if (delta.isNotBlank()) hasText = true
                emit(delta)
            }
        }
        if (!hasText) throw AiException(AiError(AiErrorKind.EMPTY_RESPONSE))
    } catch (error: CancellationException) {
        runCatching { session.cancel() }
        throw error
    } finally {
        session.close()
    }
}.catch { error ->
    when (error) {
        is CancellationException, is AiException -> throw error
        is OutOfMemoryError, is LinkageError ->
            throw AiException(AiError(AiErrorKind.LOCAL_MODEL_LOAD_FAILED), error)
        else -> throw AiException(AiError(AiErrorKind.LOCAL_MODEL_INFERENCE_FAILED), error)
    }
}.flowOn(Dispatchers.IO)
