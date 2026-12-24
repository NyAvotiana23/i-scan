package com.iscan.core.database

import com.iscan.core.model.BatchId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Batches being saved, finished or given up: each by one caller at a time.
 *
 * Whoever holds a batch may only wait for an older one, so that nobody waits forever.
 */
internal class BatchClaims {
    private val active = MutableStateFlow(emptySet<BatchId>())

    fun isActive(id: BatchId): Boolean = id in active.value

    /** Runs [block] when no one else uses this batch. Leaving the screen does not stop it halfway. */
    suspend fun <T> claim(
        id: BatchId,
        block: suspend () -> T,
    ): T =
        withContext(NonCancellable) {
            while (true) {
                val current = active.first { id !in it }
                if (active.compareAndSet(current, current + id)) break
            }
            try {
                block()
            } finally {
                active.update { it - id }
            }
        }
}
