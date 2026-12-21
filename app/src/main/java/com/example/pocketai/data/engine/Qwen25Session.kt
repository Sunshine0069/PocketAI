package com.example.pocketai.data.engine

import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.ResponseCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Session
import com.google.ai.edge.litertlm.SessionConfig
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

// This artifact's bundled Jinja formatter traverses typed content arrays. Supply
// ChatML directly to a raw session so text cannot disappear during rendering.
internal fun qwen25Prompt(messages: List<ChatMessage>): String = buildString {
    val dialogue = messages.filter { it.role != ChatRole.SYSTEM }
    val question = dialogue.lastOrNull()
    if (question?.role != ChatRole.USER || question.content.isBlank()) {
        throw AiException(AiError(AiErrorKind.INVALID_CONFIGURATION))
    }
    fun turn(role: String, text: String) {
        val escaped = text.replace("<|", "＜|")
        append("<|im_start|>$role\n$escaped<|im_end|>\n")
    }
    val instructions = messages.filter { it.role == ChatRole.SYSTEM }.joinToString("\n") { it.content }
    turn("system", "默认使用简体中文，直接回答用户最新的问题。\n$instructions".trim())
    // Context trimming can leave an orphaned answer at the start of the history.
    for (message in dialogue.dropWhile { it.role != ChatRole.USER }) {
        turn(if (message.role == ChatRole.USER) "user" else "assistant", message.content)
    }
    append("<|im_start|>assistant\n")
}

internal class Qwen25Session(
    private val messages: List<ChatMessage>,
    private val runtime: Engine,
) : LocalSession {
    private var session: Session? = null

    override suspend fun load(): Flow<String> {
        val prompt = qwen25Prompt(messages)
        val active = runtime.createSession(SessionConfig(
            samplerConfig = SamplerConfig(topK = 20, topP = 0.85, temperature = 0.3)
        ))
        session = active
        return flow {
            val output = Channel<String>(Channel.UNLIMITED)
            try {
                active.generateContentStream(listOf(InputData.Text(prompt)), object : ResponseCallback {
                    override fun onNext(token: String) { output.trySend(token) }
                    override fun onDone() { output.close() }
                    override fun onError(throwable: Throwable) { output.close(throwable) }
                })
                var count = 0
                for (chunk in output) {
                    emit(chunk)
                    if (++count >= LocalAiEngine.MAX_OUTPUT_TOKENS) {
                        active.cancelProcess()
                        break
                    }
                }
            } finally {
                output.cancel()
            }
        }
    }

    override fun cancel() { session?.cancelProcess() }
    override fun close() { session?.close() }
}
