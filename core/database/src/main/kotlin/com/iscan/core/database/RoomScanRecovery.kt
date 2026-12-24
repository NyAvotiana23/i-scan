package com.iscan.core.database

import com.iscan.core.model.BatchId
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.PendingScan
import com.iscan.core.model.SavedScan
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Beyond that, the batch is probably what stops the application: it must not prevent it from starting. */
private const val MAX_AUTOMATIC_ATTEMPTS = 3

@Singleton
internal class RoomScanRecovery
    @Inject
    constructor(
        private val store: ImageStore,
        private val transaction: ImageTransaction,
    ) : ScanRecovery {
        private val resuming = Mutex()

        override val pending: StateFlow<List<PendingScan>> = transaction.pending
        override val recovered = MutableStateFlow(emptyList<SavedScan>())

        override suspend fun resumeAtStartup() {
            resumeAll { batch -> store.recordAttempt(batch.id) <= MAX_AUTOMATIC_ATTEMPTS }
            transaction.clean()
        }

        override suspend fun retry() = resumeAll { true }

        // Published images need nothing more: without its batch, the next cleaning sets them aside.
        override suspend fun discard(batchId: BatchId) =
            transaction.claim(batchId) {
                store.forget(batchId)
                transaction.setPending(batchId, cause = null)
            }

        override fun dismissRecovered() {
            recovered.value = emptyList()
        }

        private suspend fun resumeAll(mayTry: suspend (ImageBatch) -> Boolean) =
            resuming.withLock {
                // A batch being saved right now is not an interrupted one.
                store.pendingBatches().filterNot { transaction.isActive(it.id) }.forEach { batch ->
                    if (mayTry(batch)) {
                        val result = transaction.save(batch)
                        if (result is Outcome.Success) recovered.update { it + result.value }
                    } else {
                        transaction.setPending(batch.id, StorageError.INTERRUPTED)
                    }
                }
            }
    }
