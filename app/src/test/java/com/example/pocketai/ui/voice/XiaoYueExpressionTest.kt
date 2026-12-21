package com.example.pocketai.ui.voice

import com.example.pocketai.viewmodel.VoiceStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaoYueExpressionTest {
    @Test
    fun clarificationRaisesOneBrowButDistressStillTakesPriority() {
        assertEquals(XiaoYueExpression.Curious, expressionFor(VoiceStage.Thinking, "这是什么意思", ""))
        assertEquals(XiaoYueExpression.Curious, expressionFor(VoiceStage.Speaking, "", "我没听清"))
        assertEquals(XiaoYueExpression.Caring, expressionFor(VoiceStage.Speaking, "有点难过", "我没听清"))
        assertEquals(XiaoYueExpression.Gentle, expressionFor(VoiceStage.Listening, "", "我没听清"))
        val pose = shanNiuPose(VoiceStage.Thinking, 0f, 0f, 0f, 0f, 0f, curiosity = 1f)
        assertTrue(pose.browOffset > 0f)
    }

    @Test
    fun distressTakesPriorityOverPositiveWordsAndEncouragement() {
        assertEquals(XiaoYueExpression.Caring, expressionFor(VoiceStage.Listening, "我今天不开心", ""))
        assertEquals(XiaoYueExpression.Caring, expressionFor(VoiceStage.Speaking, "有点难过", "你太棒了"))
    }

    @Test
    fun recognizesGoodNewsComplimentsAndComfort() {
        assertEquals(XiaoYueExpression.Happy, expressionFor(VoiceStage.Thinking, "我终于考过了", ""))
        assertEquals(XiaoYueExpression.Shy, expressionFor(VoiceStage.Speaking, "你真温柔", "谢谢"))
        assertEquals(XiaoYueExpression.Caring, expressionFor(VoiceStage.Speaking, "", "辛苦啦"))
        assertEquals(XiaoYueExpression.Gentle, expressionFor(VoiceStage.Speaking, "天气怎么样", "今天晴"))
    }

    @Test
    fun previousAnswerDoesNotLeakIntoNextTurnOrMutedState() {
        assertEquals(XiaoYueExpression.Gentle, expressionFor(VoiceStage.Listening, "", "恭喜"))
        assertEquals(XiaoYueExpression.Gentle, expressionFor(VoiceStage.Muted, "好开心", "恭喜"))
        assertEquals(XiaoYueExpression.Gentle, expressionFor(VoiceStage.Ready, "好开心", "恭喜"))
    }

    @Test
    fun lidsCloseAndReopenBetweenDoubleBlinks() {
        assertEquals(0f, eyeOpenness(6130f), 0f)
        assertEquals(1f, eyeOpenness(6290f), 0f)
        assertEquals(0f, eyeOpenness(6460f), 0f)
        assertTrue(eyeOpenness(6500f) in 0.1f..0.8f)
        assertEquals(eyeOpenness(0f), eyeOpenness(FACE_CYCLE_MS.toFloat()), 0f)
    }
}
