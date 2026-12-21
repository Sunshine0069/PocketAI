package com.example.pocketai.ui.voice

import com.example.pocketai.viewmodel.VoiceStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShanNiuMotionTest {
    @Test
    fun singingClosesEyesAndRoundsLipsWithoutLosingAudioSync() {
        val ordinary = pose(time = 1000f, level = .8f)
        val singing = shanNiuPose(VoiceStage.Speaking, 1000f, .8f, 1f, 0f, 0f, singing = 1f)
        assertEquals(0f, singing.lids, .001f)
        assertEquals(ordinary.jaw, singing.jaw, .001f)
        assertTrue(singing.roundness > ordinary.roundness)
        assertTrue(singing.roll != ordinary.roll)
        val released = shanNiuPose(VoiceStage.Listening, 1000f, .8f, 0f, 0f, 0f, singing = 1f)
        assertEquals(1f, released.lids, .001f)
        assertEquals(0f, released.jaw, .001f)
    }

    @Test
    fun touchRespondsWithoutUnmutingOrOpeningTheJaw() {
        val tap = shanNiuPose(VoiceStage.Listening, 0f, 1f, 0f, 0f, 0f, tap = 1f)
        assertTrue(tap.lift > 0f && tap.smile > 0f && tap.lids < .2f)
        assertEquals(0f, tap.jaw, 0f)
        assertEquals(pose(VoiceStage.Muted),
            shanNiuPose(VoiceStage.Muted, 200f, 1f, 1f, 1f, 1f, 1f, 1f, 1f))
    }

    @Test
    fun enhancedMotionStaysInsidePortraitBounds() {
        for (stage in VoiceStage.entries) for (t in 0..FACE_CYCLE_MS step 32) {
            val frame = shanNiuPose(stage, t.toFloat(), .95f, 1f, 0f, 1f, 1f, 1f, .4f)
            assertTrue(frame.lift in -14f..14f && frame.lids in 0f..1f)
            assertTrue(frame.roundness in 0f..1f && frame.blush in 0f..1f)
        }
    }

    private fun pose(
        stage: VoiceStage = VoiceStage.Speaking,
        time: Float = 0f,
        level: Float = 0f,
        happy: Float = 0f,
        caring: Float = 0f,
        shy: Float = 0f,
    ) = shanNiuPose(stage, time, level, happy, caring, shy)

    @Test
    fun onlySpeechOpensTheMouthAndNoiseDoesNot() {
        for (stage in VoiceStage.entries.filterNot { it == VoiceStage.Speaking }) {
            assertEquals(0f, pose(stage, level = 1f).jaw, 0f)
        }
        assertEquals(0f, pose(level = 0.03f).jaw, 0f)
        assertEquals(0f, pose(level = Float.NaN).jaw, 0f)
        assertTrue(pose(level = 0.2f).jaw < pose(level = 0.75f).jaw)
        assertEquals(1f, pose(level = 2f).jaw, 0f)
    }

    @Test
    fun responseIsIndependentOfFrameRateAndReleasesSmoothly() {
        val once = nextMouthLevel(0f, 1f, 32_000_000L)
        val first = nextMouthLevel(0f, 1f, 16_000_000L)
        val twice = nextMouthLevel(first, 1f, 16_000_000L)
        assertEquals(once, twice, 0.0001f)
        assertTrue(first > 1f - nextMouthLevel(1f, 0f, 16_000_000L))
        assertEquals(0f, pose(level = nextMouthLevel(1f, 0f, 200_000_000L)).jaw, 0f)
    }

    @Test
    fun silentMuteFreezesAllFeaturesAndBlinkDoesNotInterruptSpeech() {
        val muted = pose(VoiceStage.Muted)
        assertEquals(muted, pose(VoiceStage.Muted, 2321f, 1f, happy = 1f, shy = 1f))
        assertEquals(0f, muted.lids, 0f)
        val blink = pose(time = 2750f, level = 0.7f)
        assertEquals(0f, blink.lids, 0f)
        assertEquals(pose(level = 0.7f).jaw, blink.jaw, 0f)
    }

    @Test
    fun breathingLoopsWithoutJumpingOrUncoveringTheCrop() {
        val end = pose(time = FACE_CYCLE_MS.toFloat())
        assertEquals(pose().lift, end.lift, 0.001f)
        assertEquals(pose().roll, end.roll, 0.001f)
        assertTrue(pose(time = 1000f).lift < -5f)
        for (time in 0..FACE_CYCLE_MS step 16) {
            assertTrue(pose(VoiceStage.Listening, time.toFloat(), shy = 1f).lift in -16f..16f)
        }
    }

    @Test
    fun feelingsControlDistinctFeatures() {
        val happy = pose(happy = 1f)
        val shy = pose(shy = 1f)
        val caring = pose(caring = 1f)
        assertTrue(happy.smile > shy.smile && shy.smile > caring.smile)
        assertTrue(shy.blush > happy.blush && shy.lids < happy.lids)
        assertTrue(caring.brow > happy.brow)
    }
}
