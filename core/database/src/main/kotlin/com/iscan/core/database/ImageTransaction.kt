package com.iscan.core.database

import com.iscan.core.model.BatchChange
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageStore
import com.iscan.core.model.OcrQueue
import com.iscan.core.model.Outcome
import com.iscan.core.model.PendingScan
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.SavedScan
import com.iscan.core.model.StepListener
import com.iscan.core.model.StorageError
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Beyond that, the batch is probably what stops the application: it must not prevent it from starting. */
private const val MAX_AUTOMATIC_ATTEMPTS = 3

/**
 * Keeps files and database consistent.
 *
 * Files reach their final place before the transaction that mentions them, and leave it after the one that
 * forgets them. A batch is forgotten last: until then, saving it again finishes the work without a duplicate.
 */
@Singleton
internal class ImageTransaction
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val store: ImageStore,
        private val rules: RulesProvider,
        private val queue: OcrQueue,
    ) {
        /** Held from the publication to the end of the transaction, so that the cleaning sees both or none. */
        private val publishing = Mutex()
        val claims = BatchClaims()

        /**
         * Saving one of these again is a request of the user, so the older batches that it waits for are tried too.
         *
         * Forgotten with the process: a screen restored after a crash saves again by itself, and must not force
         * the batch that caused the crash.
         */
        private val failedSaves: MutableSet<BatchId> = ConcurrentHashMap.newKeySet()

        /** Batches kept on the phone after a failure. */
        val pending = MutableStateFlow(emptyList<PendingScan>())

        /**
         * Saves a new batch. Returns the first result if it was already saved.
         *
         * After a refusal, the user can still correct the request: nothing is left pending.
         */
        suspend fun save(batch: ImageBatch): Outcome<SavedScan, DocumentError> {
            if (batch.images.isEmpty()) return Outcome.Failure(DocumentError.NoImage)
            return claims.claim(batch.id) {
                val isForced = batch.id in failedSaves
                val result = database.findSaved(batch.id) ?: prepareAndCommit(batch, isForced)
                val failure = (result as? Outcome.Failure)?.error
                if ((failure as? DocumentError.Storage)?.pendingBatch != null) {
                    failedSaves += batch.id
                    setPending(batch.id, failure)
                } else {
                    failedSaves -= batch.id
                    store.forget(batch.id, keepImages = true)
                    setPending(batch.id, cause = null)
                }
                if (result is Outcome.Success) {
                    // The caller tells the user. If this write fails, the user is told twice.
                    write { Outcome.Success(database.savedBatches().setReported(listOf(batch.id.value))) }
                }
                result
            }
        }

        /**
         * Saves a document of an import: all of its images, or nothing.
         *
         * A failure leaves nothing on the phone: the import itself knows what is left to do.
         */
        suspend fun saveImported(
            batch: ImageBatch,
            onStep: StepListener,
        ): Outcome<SavedScan, DocumentError> =
            claims.claim(batch.id) {
                val first = database.findSaved(batch.id) ?: prepareAndCommit(batch, isForced = false, onStep)
                // The store needs two tries to tell a damaged image from a lack of memory.
                val isUnclear = (first.errorOrNull() as? DocumentError.Storage)?.cause == StorageError.OUT_OF_MEMORY
                val result = if (isUnclear) prepareAndCommit(batch, isForced = false, onStep) else first
                store.forget(batch.id, keepImages = false)
                result
            }

        /** Finishes a batch left on the phone, or keeps it in [pending] with the reason. */
        suspend fun finish(
            id: BatchId,
            isForced: Boolean = false,
        ) = claims.claim(id) {
            // Read again: the batch may have been saved or given up in the meantime.
            val staged = store.stagedBatches().find { it.id == id }
            val batch = staged?.batch
            val result =
                when {
                    staged == null -> {
                        null
                    }

                    batch == null -> {
                        database.findSaved(id)
                            ?: Outcome.Failure(DocumentError.Storage(StorageError.UNREADABLE_IMAGE, id))
                    }

                    !isForced && staged.attempts >= MAX_AUTOMATIC_ATTEMPTS -> {
                        database.findSaved(id) ?: Outcome.Failure(DocumentError.Storage(StorageError.INTERRUPTED, id))
                    }

                    else -> {
                        store.setAttempts(id, staged.attempts + 1)
                        val saved = database.findSaved(id) ?: prepareAndCommit(batch, isForced)
                        // Only the attempts that stopped the application count.
                        store.setAttempts(id, 0)
                        saved
                    }
                }
            if (result is Outcome.Success) store.forget(id, keepImages = true)
            setPending(id, (result as? Outcome.Failure)?.error)
        }

        /** Runs [change] in a transaction, then deletes the files that it no longer needs. */
        suspend fun change(change: suspend () -> Outcome<List<String>, DocumentError>): Outcome<Unit, DocumentError> =
            withContext(NonCancellable) {
                when (val result = write { change() }) {
                    is Outcome.Failure -> {
                        result
                    }

                    is Outcome.Success -> {
                        store.delete(result.value)
                        Outcome.Success(Unit)
                    }
                }
            }

        suspend fun clean() =
            publishing.withLock { store.clean(database.images().allFileNames().toSet(), claims::isActive) }

        /** Updates [pending] without changing its order; a null [cause] removes the batch. */
        fun setPending(
            id: BatchId,
            cause: DocumentError?,
        ) = pending.update { all ->
            when {
                cause == null -> all.filter { it.batchId != id }
                all.none { it.batchId == id } -> all + PendingScan(id, cause)
                else -> all.map { if (it.batchId == id) PendingScan(id, cause) else it }
            }
        }

        private suspend fun prepareAndCommit(
            batch: ImageBatch,
            isForced: Boolean,
            onStep: StepListener = { _, _ -> },
        ): Outcome<SavedScan, DocumentError> =
            when (val prepared = store.prepare(batch, onStep)) {
                is Outcome.Failure -> {
                    val kept = batch.id.takeIf { prepared.error.isKept }
                    Outcome.Failure(DocumentError.Storage(prepared.error.cause, kept))
                }

                is Outcome.Success -> {
                    val missing = prepared.value.missingImages
                    if (prepared.value.images.isEmpty() || (batch.importId != null && missing.isNotEmpty())) {
                        Outcome.Failure(DocumentError.Storage(StorageError.UNREADABLE_IMAGE, missingImages = missing))
                    } else {
                        commitInOrder(prepared.value, isForced)
                    }
                }
            }

        /** Replacing a face or page makes its older batches pointless; any other change comes after them. */
        private suspend fun commitInOrder(
            prepared: PreparedBatch,
            isForced: Boolean,
        ): Outcome<SavedScan, DocumentError> {
            val batch = prepared.batch
            val isReplacement = batch.change is BatchChange.ReplacePart
            val earlier = store.earlierThan(batch)
            // The last one is enough: it waits for those before it.
            if (!isReplacement && earlier.isNotEmpty()) {
                finish(earlier.last(), isForced)
                if (store.earlierThan(batch).isNotEmpty()) {
                    return Outcome.Failure(DocumentError.Storage(StorageError.WAITING_FOR_EARLIER, batch.id))
                }
            }
            val replaced = if (isReplacement) earlier else emptyList()
            val result = commit(prepared, replaced)
            // Marked as saved, they only have to be forgotten.
            if (result is Outcome.Success) replaced.forEach { finish(it) }
            return result
        }

        private suspend fun commit(
            prepared: PreparedBatch,
            replacedBatches: List<BatchId>,
        ): Outcome<SavedScan, DocumentError> {
            val batch = prepared.batch
            val result =
                publishing.withLock {
                    if (!store.publish(prepared)) {
                        return Outcome.Failure(DocumentError.Storage(StorageError.WRITE_FAILED, batch.id))
                    }
                    write(batch.id) { database.record(prepared, replacedBatches, rules) }
                }
            // After a refusal, the new images stay where they are: the next cleaning sets them aside.
            return when (result) {
                is Outcome.Failure -> {
                    result
                }

                is Outcome.Success -> {
                    queue.start()
                    store.delete(result.value.unusedFiles)
                    Outcome.Success(result.value.saved)
                }
            }
        }

        private suspend fun <T> write(
            pendingBatch: BatchId? = null,
            block: suspend () -> Outcome<T, DocumentError>,
        ): Outcome<T, DocumentError> = database.writeSafely({ DocumentError.Storage(it, pendingBatch) }, block)
    }

/** What two batches cannot change in any order; null when the order does not matter. */
private fun BatchChange.sharedTarget(): String? =
    when (this) {
        is BatchChange.NewDocument -> null
        is BatchChange.AddParts -> "document $documentId"
        is BatchChange.AddImage -> "part $partId"
        is BatchChange.ReplacePart -> "part $partId"
    }

/** Batches waiting on the phone that must not be saved after [batch], oldest first. */
private suspend fun ImageStore.earlierThan(batch: ImageBatch): List<BatchId> {
    val target = batch.change.sharedTarget() ?: return emptyList()
    return stagedBatches()
        .takeWhile { it.id != batch.id }
        .filter { it.batch?.change?.sharedTarget() == target }
        .map { it.id }
}

private fun <E> Outcome<*, E>.errorOrNull(): E? = (this as? Outcome.Failure)?.error

private suspend fun IScanDatabase.findSaved(id: BatchId): Outcome<SavedScan, DocumentError>? {
    val found = writeSafely({ it }) { Outcome.Success(savedBatches().find(id.value)) }
    // After a failure, copying the images matters more: the transaction that follows checks again.
    return (found as? Outcome.Success)?.value?.let { Outcome.Success(it.toModel()) }
}
