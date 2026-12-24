package com.iscan.core.database

import android.database.SQLException
import android.util.Log
import androidx.room3.withWriteTransaction
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageStore
import com.iscan.core.model.OcrQueue
import com.iscan.core.model.Outcome
import com.iscan.core.model.PendingScan
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.SavedScan
import com.iscan.core.model.StorageError
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ImageTransaction"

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
        private val active = MutableStateFlow(emptySet<BatchId>())

        /** Batches kept on the phone after a failure. */
        val pending = MutableStateFlow(emptyList<PendingScan>())

        fun isActive(id: BatchId): Boolean = id in active.value

        /** Saves a batch, or finishes it if it had started. Returns the first result if it was already saved. */
        suspend fun save(batch: ImageBatch): Outcome<SavedScan, DocumentError> {
            if (batch.images.isEmpty()) return Outcome.Failure(DocumentError.NoImage)
            return claim(batch.id) {
                val saved = findSaved(batch.id)
                val result = if (saved != null) Outcome.Success(saved) else prepareAndCommit(batch)
                val failure = (result as? Outcome.Failure)?.error as? DocumentError.Storage
                if (failure?.pendingBatch == null) {
                    store.forget(batch.id)
                    setPending(batch.id, cause = null)
                } else {
                    setPending(batch.id, failure.cause)
                }
                result
            }
        }

        /** Runs [block] when no other save uses this batch. Leaving the screen does not stop it halfway. */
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

        /** Runs [change] in a transaction, then deletes the files that it no longer needs. */
        suspend fun change(change: suspend () -> Outcome<List<String>, DocumentError>): Outcome<Unit, DocumentError> =
            withContext(NonCancellable) {
                when (val result = write(pendingBatch = null) { change() }) {
                    is Outcome.Failure -> {
                        result
                    }

                    is Outcome.Success -> {
                        store.delete(result.value)
                        Outcome.Success(Unit)
                    }
                }
            }

        suspend fun clean() = publishing.withLock { store.clean(database.images().allFileNames().toSet(), ::isActive) }

        /** Updates [pending]; a null [cause] removes the batch. */
        fun setPending(
            id: BatchId,
            cause: StorageError?,
        ) = pending.update { all ->
            all.filter { it.batchId != id } + listOfNotNull(cause?.let { PendingScan(id, it) })
        }

        private suspend fun findSaved(id: BatchId): SavedScan? =
            when (val found = write(pendingBatch = null) { Outcome.Success(database.savedBatches().find(id.value)) }) {
                is Outcome.Success -> found.value?.toModel()

                // Copying the images matters more: the transaction that follows checks again.
                is Outcome.Failure -> null
            }

        private suspend fun prepareAndCommit(batch: ImageBatch): Outcome<SavedScan, DocumentError> =
            when (val prepared = store.prepare(batch)) {
                is Outcome.Failure -> {
                    val kept = batch.id.takeIf { prepared.error.isKept }
                    Outcome.Failure(DocumentError.Storage(prepared.error.cause, kept))
                }

                is Outcome.Success -> {
                    if (prepared.value.images.isEmpty()) {
                        Outcome.Failure(DocumentError.Storage(StorageError.UNREADABLE_IMAGE))
                    } else {
                        commit(prepared.value)
                    }
                }
            }

        private suspend fun commit(prepared: PreparedBatch): Outcome<SavedScan, DocumentError> {
            val batch = prepared.batch
            val new = NewImages(prepared.images, batch.source)
            var replaced = emptyList<String>()
            val result =
                publishing.withLock {
                    if (!store.publish(prepared)) {
                        return Outcome.Failure(DocumentError.Storage(StorageError.WRITE_FAILED, batch.id))
                    }
                    write(batch.id) {
                        when (val applied = database.apply(batch.change, new)) {
                            is Outcome.Failure -> {
                                applied
                            }

                            is Outcome.Success -> {
                                replaced = applied.value.replacedFiles
                                database.refresh(applied.value.documentId, rules.current(), applied.value.partId)
                                val saved = SavedScan(applied.value.documentId, prepared.missingImages)
                                database.savedBatches().insert(saved.toEntity(batch.id.value))
                                Outcome.Success(saved)
                            }
                        }
                    }
                }
            // After a refusal, the new images stay where they are: the next cleaning sets them aside.
            if (result is Outcome.Success) {
                queue.start()
                store.delete(replaced)
            }
            return result
        }

        private suspend fun <T> write(
            pendingBatch: BatchId?,
            block: suspend () -> Outcome<T, DocumentError>,
        ): Outcome<T, DocumentError> =
            try {
                database.withWriteTransaction { block() }
            } catch (e: SQLException) {
                // Only the kind of failure: its message could contain what is being saved.
                Log.w(TAG, "Transaction cancelled: ${e.javaClass.simpleName}")
                Outcome.Failure(DocumentError.Storage(StorageError.WRITE_FAILED, pendingBatch))
            }
    }
