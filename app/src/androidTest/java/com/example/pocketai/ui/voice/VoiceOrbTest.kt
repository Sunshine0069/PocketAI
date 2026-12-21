package com.example.pocketai.ui.voice

import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.pocketai.viewmodel.VoiceStage
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceOrbTest {
    @Test fun tapsAreDeliveredOnceAndFollowTheCurrentStage() {
        val stage = mutableStateOf(VoiceStage.Muted)
        val taps = mutableListOf<VoiceStage>()
        val rendered = LinkedBlockingQueue<VoiceStage>()
        val actions = listOf(VoiceStage.Muted, VoiceStage.Listening, VoiceStage.Speaking)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val current = stage.value
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        VoiceOrb(current, { taps.add(current) }, Modifier.size(270.dp))
                    }
                    SideEffect { rendered.offer(current) }
                }
            }
            for (current in actions) {
                scenario.onActivity { stage.value = current }
                assertEquals(current, rendered.poll(5, TimeUnit.SECONDS))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    val root = activity.window.decorView
                    val now = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(now, now, action, root.width / 2f, root.height / 2f, 0)
                        try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
                    }
                }
            }
            scenario.onActivity { assertEquals(actions, taps) }
        }
    }
}
