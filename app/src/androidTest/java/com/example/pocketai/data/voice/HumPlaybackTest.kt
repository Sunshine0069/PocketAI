package com.example.pocketai.data.voice

import androidx.test.platform.app.InstrumentationRegistry
import com.example.pocketai.PocketAiApplication
import com.example.pocketai.domain.chat.HumComposer
import com.example.pocketai.domain.chat.HumStyle
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class HumPlaybackTest {
    @Test fun cancelThenPlayNewTune() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PocketAiApplication
        val composer = HumComposer()
        withContext(Dispatchers.Main) {
            val speaker = app.container.createReplySpeaker()
            val started = CompletableDeferred<Unit>()
            try {
                val first = launch {
                    speaker.hum(composer.next(HumStyle.BRIGHT), app.assets, true, false) { started.complete(Unit) }
                }
                withTimeout(5000L) { started.await() }
                delay(300L)
                speaker.stop()
                withTimeout(2000L) { first.join() }
                assertTrue(first.isCancelled)
                assertEquals(0f, speaker.level.value)
                var played = false
                val error = withTimeout(15000L) {
                    speaker.hum(composer.next(HumStyle.BRIGHT), app.assets, true, false) { played = true }
                }
                assertNull(error)
                assertTrue(played)
            } finally {
                speaker.destroy()
            }
        }
    }
}
