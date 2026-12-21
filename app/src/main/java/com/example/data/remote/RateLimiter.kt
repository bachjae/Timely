package com.example.data.remote

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Lets callers start at most one request per [intervalMs]. A caller cancelled while it queues
 * throws out of [await], so its request is never sent and does not use up a turn.
 */
internal class RateLimiter(
    private val intervalMs: Long,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    private val mutex = Mutex()
    private var lastStart: Long? = null

    suspend fun await() = mutex.withLock {
        lastStart?.let { delay(it + intervalMs - clock()) }
        currentCoroutineContext().ensureActive()
        lastStart = clock()
    }
}
