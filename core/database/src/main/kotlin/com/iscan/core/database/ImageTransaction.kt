package com.iscan.core.database

import androidx.room3.withWriteTransaction
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ImageUri
import com.iscan.core.model.OrphanCleaner
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps files and database consistent.
 *
 * Files reach their final place before the transaction that refers to them, and leave it after the one that
 * forgets them. An interruption can therefore leave a useless file, never a document without its image.
 */
@Singleton
internal class ImageTransaction
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val store: ImageStore,
    ) : OrphanCleaner {
        /** The cleaning must not see files whose transaction is not finished. */
        private val mutex = Mutex()

        /** Saves [images], then runs [change] in a transaction. Keeps nothing if it is refused or fails. */
        suspend fun <T> save(
            images: List<ImageUri>,
            change: suspend (List<StoredImage>) -> Outcome<T, DocumentError>,
        ): Outcome<T, DocumentError> =
            // Leaving the screen must neither lose a scan nor stop between the files and the database.
            withContext(NonCancellable) {
                mutex.withLock {
                    when (val staged = store.stage(images)) {
                        is Outcome.Failure -> Outcome.Failure(DocumentError.Storage(staged.error))
                        is Outcome.Success -> commit(staged.value, change)
                    }
                }
            }

        /** Runs [change] in a transaction, then deletes the files that it no longer needs. */
        suspend fun change(change: suspend () -> Outcome<List<String>, DocumentError>): Outcome<Unit, DocumentError> =
            withContext(NonCancellable) {
                when (val result = database.withWriteTransaction { change() }) {
                    is Outcome.Failure -> {
                        result
                    }

                    is Outcome.Success -> {
                        store.delete(result.value)
                        Outcome.Success(Unit)
                    }
                }
            }

        override suspend fun removeOrphanFiles() =
            mutex.withLock { store.deleteAllExcept(database.images().allFileNames().toSet()) }

        private suspend fun <T> commit(
            images: List<StoredImage>,
            change: suspend (List<StoredImage>) -> Outcome<T, DocumentError>,
        ): Outcome<T, DocumentError> {
            var isSaved = false
            try {
                if (!store.publish(images)) return Outcome.Failure(DocumentError.Storage(StorageError.WRITE_FAILED))
                val result = database.withWriteTransaction { change(images) }
                isSaved = result is Outcome.Success
                return result
            } finally {
                if (!isSaved) store.delete(images.map { it.name })
            }
        }
    }
