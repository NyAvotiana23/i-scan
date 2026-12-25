package com.iscan.core.database

import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.Outcome
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.SavedScan

internal data class RecordedBatch(
    val saved: SavedScan,
    /** Files that the database no longer mentions. */
    val unusedFiles: List<String> = emptyList(),
)

/**
 * Writes a batch whose images are published, and everything that says it is done. Call it inside a transaction.
 *
 * Returns the first result if the batch was already saved.
 */
internal suspend fun IScanDatabase.record(
    prepared: PreparedBatch,
    replacedBatches: List<BatchId>,
    rules: RulesProvider,
): Outcome<RecordedBatch, DocumentError> {
    val alreadySaved = savedBatches().find(prepared.batch.id.value)
    val importId = prepared.batch.importId
    return when {
        alreadySaved != null -> Outcome.Success(RecordedBatch(alreadySaved.toModel()))

        // Checked here and nowhere else: a cancelled import cannot create one more document.
        importId != null && !imports().isRunning(importId) -> Outcome.Failure(DocumentError.NotFound)

        else -> recordNew(prepared, replacedBatches, rules)
    }
}

private suspend fun IScanDatabase.recordNew(
    prepared: PreparedBatch,
    replacedBatches: List<BatchId>,
    rules: RulesProvider,
): Outcome<RecordedBatch, DocumentError> {
    val batch = prepared.batch
    val importId = batch.importId
    val origins = batch.images.associate { it.name to it.origin }
    val new = NewImages(prepared.images, batch.source, batch.createdAtMillis, origins)
    return when (val applied = apply(batch.change, new)) {
        is Outcome.Failure -> {
            applied
        }

        is Outcome.Success -> {
            refreshAfter(batch.change, applied.value, rules.current())
            val saved = SavedScan(applied.value.documentId, prepared.missingImages)
            // An import has its own report.
            savedBatches().insert(saved.toEntity(batch.id.value, isToReport = importId == null))
            savedBatches().replace(replacedBatches, saved.documentId)
            if (importId != null) imports().insert(ImportedDocumentEntity(batch.id.value, importId))
            Outcome.Success(RecordedBatch(saved, applied.value.replacedFiles))
        }
    }
}
