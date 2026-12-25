package com.iscan.core.database

import androidx.room3.withWriteTransaction
import com.iscan.core.model.BatchChange
import com.iscan.core.model.BatchId
import com.iscan.core.model.BatchImage
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportState
import com.iscan.core.model.ImportStore
import com.iscan.core.model.ImportedImage
import com.iscan.core.model.Outcome
import com.iscan.core.model.SavedScan
import com.iscan.core.model.StepListener
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

private val ONGOING = setOf(ImportState.RUNNING, ImportState.SUSPENDED)

internal class RoomImportStore
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val transaction: ImageTransaction,
    ) : ImportStore {
        private val imports = database.imports()

        override fun observe(): Flow<StoredImport?> = imports.observe().map { it?.toModel() }.distinctUntilChanged()

        override suspend fun fingerprints(): Set<String> = database.images().fingerprints().toSet()

        override suspend fun add(
            id: String,
            plan: String,
        ): Outcome<Boolean, StorageError> =
            database.writeSafely({ it }) {
                val isAdded = !imports.hasAny()
                if (isAdded) imports.insert(ImportBatchEntity(id, ImportState.RUNNING, plan))
                Outcome.Success(isAdded)
            }

        override suspend fun startDocument(
            id: String,
            key: String,
        ): Int =
            database.withWriteTransaction {
                imports.start(id, key)
                // Null once the import is forgotten: there is nothing left to give up.
                imports.attempts(id) ?: 1
            }

        override suspend fun resetAttempts(id: String) = imports.resetAttempts(id)

        override suspend fun createDocument(
            id: String,
            key: String,
            categoryId: Long,
            images: List<ImportedImage>,
            onStep: StepListener,
        ): Outcome<SavedScan, DocumentError> =
            transaction.saveImported(
                ImageBatch(
                    id = BatchId(key),
                    createdAtMillis = System.currentTimeMillis(),
                    change = BatchChange.NewDocument(categoryId, ZoneId.systemDefault().id, importId = id),
                    source = DocumentSource.IMPORT,
                    images = images.map { BatchImage(it.uri.value, "${UUID.randomUUID()}.jpg", it.origin) },
                ),
                onStep,
            )

        override suspend fun fail(
            id: String,
            key: String,
            failure: ImportFailure,
        ) {
            database.withWriteTransaction {
                if (imports.isRunning(id)) {
                    imports.insert(ImportedDocumentEntity(key, id, failure.error, failure.uri))
                }
            }
        }

        override suspend fun close(
            id: String,
            state: ImportState,
        ): Outcome<Unit, StorageError> =
            database.writeSafely({
                it
            }) {
                Outcome.Success(
                    imports.change(id, from = ONGOING, to = state),
                )
            }

        override suspend fun reopen(id: String): Outcome<Unit, StorageError> =
            database.writeSafely({
                it
            }) { Outcome.Success(imports.change(id, from = setOf(ImportState.SUSPENDED), to = ImportState.RUNNING)) }

        override suspend fun delete(id: String): Outcome<Unit, StorageError> =
            database.writeSafely({ it }) { Outcome.Success(imports.delete(id)) }
    }
