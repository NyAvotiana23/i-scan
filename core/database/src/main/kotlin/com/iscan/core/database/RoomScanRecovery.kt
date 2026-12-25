package com.iscan.core.database

import android.util.Log
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.PendingScan
import com.iscan.core.model.SavedScan
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.StorageError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ScanRecovery"

@Singleton
internal class RoomScanRecovery
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val store: ImageStore,
        private val transaction: ImageTransaction,
    ) : ScanRecovery {
        private val resuming = Mutex()

        /** Batches behind [recovered]. */
        private var shownIds = emptyList<String>()

        override val pending: StateFlow<List<PendingScan>> = transaction.pending
        override val recovered = MutableStateFlow(emptyList<SavedScan>())

        override suspend fun resumeAtStartup() {
            resume(isForced = false) { true }
            forgetEndedImports()
            transaction.clean()
        }

        override suspend fun retry(batchId: BatchId) = resume(isForced = true) { it == batchId }

        override suspend fun discard(batchId: BatchId) =
            transaction.claims.claim(batchId) {
                val staged = store.stagedBatches().find { it.id == batchId }
                store.forget(batchId, keepImages = false)
                transaction.change {
                    // The images may have been published without being saved.
                    val isSaved = database.savedBatches().find(batchId.value) != null
                    val images = if (isSaved) emptyList() else staged?.batch?.images.orEmpty()
                    Outcome.Success(images.map { it.name })
                }
                transaction.setPending(batchId, cause = null)
            }

        override suspend fun dismissRecovered() {
            val ids = shownIds
            recovered.value = emptyList()
            // After a failure, the user is only told once more.
            database.writeSafely({ it }) { Outcome.Success(database.savedBatches().setReported(ids)) }
        }

        private suspend fun resume(
            isForced: Boolean,
            isWanted: (BatchId) -> Boolean,
        ) = resuming.withLock {
            // A batch being saved right now is not an interrupted one.
            val interrupted =
                store.stagedBatches().filter {
                    // An import finishes its own batches: it still has the files.
                    it.batch?.importId == null && isWanted(it.id) && !transaction.claims.isActive(it.id)
                }
            interrupted.forEach { staged ->
                runCatching { transaction.finish(staged.id, isForced) }.onFailure { failure ->
                    if (failure !is Exception || failure is CancellationException) throw failure
                    // One batch must not prevent the others from being saved.
                    Log.w(TAG, "Batch not finished: ${failure.javaClass.simpleName}")
                    val cause = DocumentError.Storage(StorageError.WRITE_FAILED, staged.id)
                    transaction.setPending(staged.id, cause)
                }
            }
            showRecovered()
        }

        /** The application stopped between the end of an import and the cleaning of its last document. */
        private suspend fun forgetEndedImports() =
            store.stagedBatches().forEach { staged ->
                val importId = staged.batch?.importId
                if (importId != null && !database.imports().isRunning(importId)) {
                    transaction.claims.claim(staged.id) { store.forget(staged.id, keepImages = false) }
                }
            }

        private suspend fun showRecovered() {
            val found = database.writeSafely({ it }) { Outcome.Success(database.savedBatches().toReport()) }
            if (found is Outcome.Success) {
                // A save that is ending now gives its own answer.
                val rows = found.value.filterNot { transaction.claims.isActive(BatchId(it.id)) }
                shownIds = rows.map { it.id }
                recovered.value = rows.map { it.toModel() }
            }
        }
    }
