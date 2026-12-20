package com.example.pocketai.data.engine

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Process-scoped, single-model cache. Engine use and model mutations are mutually exclusive. */
internal class LocalEngineCache<T : AutoCloseable>(
    private val create: (String) -> T,
    private val initialize: (T) -> Unit,
    private val idleTimeout: Duration = 2.minutes,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val mutex = Mutex()
    private var cached: T? = null
    private var path: String? = null
    private var expiry: Job? = null

    // Run on the upstream flow's IO dispatcher so emissions stay in the collector's context.
    suspend fun <R> withEngine(modelPath: () -> String, block: suspend (T) -> R): R =
        mutex.withLock {
            expiry?.cancel()
            expiry = null
            var completed = false
            try {
                currentCoroutineContext().ensureActive()
                val requested = modelPath()
                if (path != requested) clearLocked()
                val engine = cached ?: create(requested).also {
                    cached = it // Also close a partially initialized engine on failure.
                    initialize(it)
                    path = requested
                }
                currentCoroutineContext().ensureActive()
                val result = block(engine)
                currentCoroutineContext().ensureActive()
                completed = true
                result
            } finally {
                if (completed) scheduleExpiry() else clearLocked()
            }
        }

    suspend fun <R> changeModel(block: suspend () -> R): R = withContext(Dispatchers.IO) {
        mutex.withLock {
            clearLocked()
            block()
        }
    }

    fun releaseWhenIdle(): Job = scope.launch {
        mutex.withLock { clearLocked() }
    }

    private fun scheduleExpiry() {
        expiry = scope.launch {
            delay(idleTimeout)
            mutex.withLock {
                ensureActive()
                expiry = null
                clearLocked()
            }
        }
    }

    private fun clearLocked() {
        expiry?.cancel()
        expiry = null
        path = null
        val engine = cached
        cached = null
        runCatching { engine?.close() }
    }
}
