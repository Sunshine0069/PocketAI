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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class LocalAiEngine(
    private val modelRepository: LocalModelRepository,
    private val cacheDir: File,
) : AiEngine {
    override val type: AiEngineType = AiEngineType.LOCAL

    override fun isAvailable(): Boolean = modelRepository.installedModel() != null

    override fun availability(): Flow<Boolean> {
        return modelRepository.state.map { it is LocalModelState.Ready }
    }

    override suspend fun generate(messages: List<ChatMessage>): String = withContext(Dispatchers.IO) {
        val installedModel = (modelRepository.state.value as? LocalModelState.Ready)?.model
            ?: throw AiException(AiError(AiErrorKind.LOCAL_MODEL_NOT_INSTALLED))
        val modelFile = File(installedModel.filePath)
        if (!modelFile.isFile) {
            throw AiException(AiError(AiErrorKind.LOCAL_MODEL_NOT_INSTALLED))
        }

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

        var engine: Engine? = null
        var conversation: Conversation? = null
        var loading = true
        try {
            currentCoroutineContext().ensureActive()
            if (!cacheDir.isDirectory) {
                cacheDir.mkdirs()
            }
            engine = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = cacheDir.absolutePath,
                ),
            )
            currentCoroutineContext().ensureActive()
            engine.initialize()
            currentCoroutineContext().ensureActive()
            conversation = engine.createConversation(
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
            loading = false

            val reply = StringBuilder()
            conversation.sendMessageAsync(latestMessage.content).collect { message ->
                currentCoroutineContext().ensureActive()
                reply.append(message.extractText())
            }
            val replyText = reply.toString().trim()
            if (replyText.isEmpty()) {
                throw AiException(AiError(AiErrorKind.EMPTY_RESPONSE))
            }
            replyText
        } catch (error: CancellationException) {
            runCatching { conversation?.cancelProcess() }
            throw error
        } catch (error: AiException) {
            throw error
        } catch (error: OutOfMemoryError) {
            throw AiException(AiError(AiErrorKind.LOCAL_MODEL_LOAD_FAILED), error)
        } catch (error: Throwable) {
            throw AiException(
                AiError(
                    if (loading) {
                        AiErrorKind.LOCAL_MODEL_LOAD_FAILED
                    } else {
                        AiErrorKind.LOCAL_MODEL_INFERENCE_FAILED
                    },
                ),
                error,
            )
        } finally {
            runCatching { conversation?.close() }
            runCatching { engine?.close() }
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

    private companion object {
        const val MAX_OUTPUT_TOKENS = 256
        const val DEFAULT_SYSTEM_INSTRUCTION = "你是一个简洁、可靠的中文 AI 助手。"
    }
}
