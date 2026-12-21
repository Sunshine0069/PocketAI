package com.example.pocketai.data.engine

import androidx.test.platform.app.InstrumentationRegistry
import com.example.pocketai.model.ChatMessage
import com.example.pocketai.model.ChatRole
import com.example.pocketai.model.LocalModelSpec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.first
import com.example.pocketai.PocketAiApplication
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class Qwen25DeviceTest {
    @Test fun distinctChineseQuestionsAndHistory() = runBlocking(Dispatchers.IO) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val spec = LocalModelSpec.QWEN25_1_5B
        val model = File(app.filesDir, "models/${spec.fileName}")
        assumeTrue("Install the Qwen2.5 Q8 model first", model.length() == spec.expectedSizeBytes)
        val runtime = (app.applicationContext as PocketAiApplication).container.runtime
        withTimeout(5000L) { runtime.ready.first { it } }
        assumeTrue("Select Qwen2.5 in settings", runtime.installedModel()?.spec == spec)
        val cache = LocalAiEngine.createCache(File(app.cacheDir, "litert-lm")) { runtime.options.value.gpu }
        val engine = LocalAiEngine(runtime, cache)
        try {
            withTimeout(120000L) {
                fun user(text: String) = ChatMessage("user", ChatRole.USER, text)
                suspend fun ask(vararg turns: ChatMessage): String {
                    val prompt = listOf(ChatMessage("system", ChatRole.SYSTEM,
                        "你是傻妞，是一个简洁、可靠的中文 AI 助手。")) + turns
                    return engine.stream(prompt).toList().joinToString("").trim()
                }
                val capital = ask(user("中国的首都是哪里？只回答城市名。"))
                val math = ask(user("17 加 8 等于多少？只回答阿拉伯数字。"))
                val color = ask(user("我的背包是蓝色的。"), ChatMessage("a", ChatRole.ASSISTANT, "好的。"),
                    user("我的背包是什么颜色？只回答颜色。"))
                val report = listOf(capital, math, color).joinToString(" | ") { it.take(90) }
                android.util.Log.i("Qwen25Check", report)
                assertTrue(report, "北京" in capital && "25" in math && "蓝" in color)
            }
        } finally {
            cache.releaseWhenIdle().join()
        }
    }
}
