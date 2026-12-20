package com.example.pocketai.viewmodel

import com.example.pocketai.model.AiError
import com.example.pocketai.model.AiErrorKind
import com.example.pocketai.model.AiException
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/** One reply, confined to the ViewModel's main dispatcher. */
internal class StreamingReply {
    private var reader: Job? = null
    var stopped = false
        private set

    fun stop() {
        stopped = true
        reader?.cancel()
    }

    // Cancel only the reader on explicit stop. Cancelling the owner must still abort saving.
    suspend fun collect(deltas: Flow<String>, onDraft: (String) -> Unit): String? = supervisorScope {
        if (stopped) return@supervisorScope null
        val text = StringBuilder()
        var published = 0
        fun publish() {
            if (text.length > published) {
                published = text.length
                onDraft(text.toString())
            }
        }

        val task = async(start = CoroutineStart.LAZY) {
            var refresh: Job? = null
            try {
                deltas.collect { delta ->
                    ensureActive()
                    text.append(delta)
                    if (published == 0) {
                        publish()
                    } else if (refresh?.isActive != true) {
                        refresh = launch {
                            delay(50.milliseconds)
                            publish()
                        }
                    }
                }
            } finally {
                refresh?.cancel()
            }
        }
        reader = task
        try {
            task.await()
        } catch (error: CancellationException) {
            ensureActive()
            if (!stopped) throw error
        } finally {
            reader = null
            if (isActive) publish()
        }

        val content = text.toString().trim()
        if (content.isEmpty() && !stopped) throw AiException(AiError(AiErrorKind.EMPTY_RESPONSE))
        content.ifEmpty { null }
    }
}
