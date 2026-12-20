package com.example.litertpoc

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var outputView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        outputView = TextView(this).apply {
            textSize = 16f
            setPadding(32, 32, 32, 32)
            setTextIsSelectable(true)
        }
        setContentView(
            ScrollView(this).apply {
                addView(outputView)
            },
        )

        val prompt = intent.getStringExtra(EXTRA_PROMPT) ?: DEFAULT_PROMPT
        val modelPath = intent.getStringExtra(EXTRA_MODEL_PATH)
            ?: File(getExternalFilesDir(null), MODEL_FILE_NAME).absolutePath
        executor.execute { runInference(File(modelPath), prompt) }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun emit(lines: MutableList<String>, line: String) {
        Log.i(TAG, line)
        runOnUiThread {
            lines += line
            outputView.text = lines.joinToString("\n")
        }
    }

    private fun runInference(modelFile: File, prompt: String) {
        val lines = mutableListOf<String>()
        emit(lines, "模型: ${modelFile.name} (${modelFile.length() / 1024 / 1024} MB)")
        var engine: Engine? = null
        try {
            val initStart = SystemClock.elapsedRealtime()
            engine = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = cacheDir.absolutePath,
                ),
            )
            engine.initialize()
            emit(lines, "初始化耗时: ${SystemClock.elapsedRealtime() - initStart} ms")

            engine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of("你是一个简洁、可靠的中文 AI 助手。"),
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = 0.7,
                    ),
                    maxOutputToken = 512,
                    thinkingConfig = ThinkingConfig(enableThinking = false),
                ),
            ).use { conversation ->
                emit(lines, "用户: $prompt")
                val genStart = SystemClock.elapsedRealtime()
                var firstTokenMs = -1L
                var chunkCount = 0
                val reply = StringBuilder()

                runBlocking {
                    conversation.sendMessageAsync(prompt).collect { message ->
                        val text = message.contents.contents
                            .filterIsInstance<Content.Text>()
                            .joinToString(separator = "") { it.text }
                        if (text.isNotEmpty()) {
                            chunkCount++
                            if (firstTokenMs < 0) {
                                firstTokenMs = SystemClock.elapsedRealtime() - genStart
                            }
                            reply.append(text)
                        }
                    }
                }
                val totalMs = SystemClock.elapsedRealtime() - genStart
                emit(
                    lines,
                    "首字耗时: $firstTokenMs ms, 总耗时: $totalMs ms, 分片: $chunkCount",
                )
                emit(lines, "助手: ${reply.toString().trim()}")
                emit(
                    lines,
                    "内存: VmHWM=${procStatusValue("VmHWM")}, VmRSS=${procStatusValue("VmRSS")}",
                )
            }
        } catch (error: Throwable) {
            Log.e(TAG, "Inference failed", error)
            emit(lines, "失败: ${error.javaClass.simpleName}: ${error.message}")
        } finally {
            engine?.close()
        }
    }

    private fun procStatusValue(key: String): String {
        return try {
            File("/proc/self/status")
                .readLines()
                .firstOrNull { it.startsWith("$key:") }
                ?.substringAfter(":")
                ?.trim()
                ?: "n/a"
        } catch (_: Exception) {
            "n/a"
        }
    }

    private companion object {
        const val TAG = "LiteRtPoc"
        const val MODEL_FILE_NAME = "qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm"
        const val DEFAULT_PROMPT =
            "请用中文简要介绍你自己，并说明你能帮助用户做什么。控制在100字以内。"
        const val EXTRA_PROMPT = "prompt"
        const val EXTRA_MODEL_PATH = "model_path"
    }
}
