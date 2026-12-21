package com.example.pocketai.ui.voice

import com.example.pocketai.viewmodel.VoiceStage
import kotlin.math.abs

internal enum class XiaoYueExpression { Gentle, Happy, Caring, Shy, Singing, Curious }

private val concerns = listOf("不开心", "不高兴", "开心不起来", "难过", "失落", "焦虑", "伤心", "想哭", "很累", "生病", "失眠", "孤独", "压力好大", "心情不好")
private val compliments = listOf("你好可爱", "你真可爱", "傻妞好可爱", "你真漂亮", "喜欢你", "声音好甜", "你真温柔")
private val goodNews = listOf("开心", "高兴", "太棒了", "好消息", "终于成功", "中奖", "升职", "考过", "太好了", "哈哈")
private val confusion = listOf("没听清", "没听懂", "不太明白", "不太确定", "能再说", "有点疑惑", "什么意思", "没看懂", "不理解", "看不懂")
private val comfort = listOf("辛苦", "抱抱", "心疼", "陪着你", "别担心", "慢慢来")

/** Prefer the speaker's words over a later change of tone in a streamed reply. */
internal fun expressionFor(stage: VoiceStage, question: String, answer: String): XiaoYueExpression {
    if (stage == VoiceStage.Muted || stage == VoiceStage.Ready) return XiaoYueExpression.Gentle
    if (stage == VoiceStage.Speaking && (answer.startsWith("♫ 《") || "\n\n♫ " in answer)) {
        return XiaoYueExpression.Singing
    }
    val reply = if (stage == VoiceStage.Listening) "" else answer.take(80)
    return when {
        concerns.any(question::contains) -> XiaoYueExpression.Caring
        compliments.any(question::contains) -> XiaoYueExpression.Shy
        confusion.any(question::contains) -> XiaoYueExpression.Curious
        goodNews.any(question::contains) -> XiaoYueExpression.Happy
        concerns.any(reply::contains) || comfort.any(reply::contains) -> XiaoYueExpression.Caring
        confusion.any(reply::contains) -> XiaoYueExpression.Curious
        "害羞" in reply || "不好意思啦" in reply -> XiaoYueExpression.Shy
        "恭喜" in reply || goodNews.any(reply::contains) -> XiaoYueExpression.Happy
        else -> XiaoYueExpression.Gentle
    }
}

/** Uneven intervals and an occasional double blink, independent of speech and stage changes. */
private val blinkTimes = intArrayOf(2750, 6130, 6460, 10900)
internal const val FACE_CYCLE_MS = 12800

internal fun eyeOpenness(timeMs: Float): Float {
    for (blink in blinkTimes) {
        val delta = timeMs - blink
        if (delta in -75f..115f) {
            return ((abs(delta) - 12f) / if (delta < 0) 63f else 103f).coerceIn(0f, 1f)
        }
    }
    return 1f
}
