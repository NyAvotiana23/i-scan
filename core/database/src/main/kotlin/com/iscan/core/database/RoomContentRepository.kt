package com.iscan.core.database

import androidx.room3.withReadTransaction
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.CorrectionOutcome
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.OcrQueue
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.TextLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class RoomContentRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val rules: RulesProvider,
        private val queue: OcrQueue,
    ) : ContentRepository {
        private val corrections = database.corrections()

        override fun observe(documentId: Long): Flow<DocumentContent?> =
            database.invalidationTracker
                .createFlow(
                    "Document",
                    "Part",
                    "ScanImage",
                    "OcrResult",
                    "DetectedCode",
                    "ExtractedField",
                    "Correction",
                    "CorrectionHistory",
                    "CustomField",
                    "DisabledField",
                    "Category",
                )
                // A book being read changes at each page: only the latest state matters.
                .conflate()
                .map {
                    val current = rules.current()
                    database.withReadTransaction { database.loadContent(documentId) }?.toModel(current)
                }.distinctUntilChanged()
                .flowOn(Dispatchers.Default)

        override fun observeLines(imageId: Long): Flow<List<TextLine>> =
            database
                .reading()
                .observeLines(imageId)
                .map { lines -> lines.map { it.toModel() } }
                .distinctUntilChanged()

        override suspend fun correctText(
            imageId: Long,
            text: String,
        ): CorrectionOutcome =
            changeText(imageId) { log, documentId, current ->
                val original = database.reading().result(imageId)?.text
                val state =
                    CorrectionState(
                        documentId = documentId,
                        imageId = imageId,
                        field = TEXT_FIELD,
                        value = text,
                        modifiedAt = System.currentTimeMillis(),
                    )
                when {
                    // Typing the original text again is the same as going back to it.
                    text == original -> current?.let { log.delete(it) }

                    current == null -> log.insert(state)

                    else -> log.update(current, state)
                }
            }

        override suspend fun restoreText(imageId: Long): CorrectionOutcome =
            changeText(imageId) { log, _, current -> current?.let { log.delete(it) } }

        override suspend fun confirmText(imageId: Long): CorrectionOutcome =
            changeText(imageId) { log, _, current ->
                current?.let { log.update(it, it.state.copy(needsReview = false)) }
            }

        override suspend fun setLabel(
            documentId: Long,
            label: String?,
        ): CorrectionOutcome {
            if (label != null && label.isBlank()) return Outcome.Failure(CorrectionError.EmptyValue)
            return database.writeSafely(CorrectionError::Storage) {
                val current = rules.current()
                val document = database.loadDocument(documentId)
                when {
                    document == null -> {
                        Outcome.Failure(CorrectionError.NotFound)
                    }

                    document.organization == Organization.FACES -> {
                        Outcome.Failure(CorrectionError.LabelFollowsCompany)
                    }

                    else -> {
                        val log = newLog()
                        val saved = corrections.labelOf(documentId)
                        // The label that is read must not become manual without a change.
                        val isSame = saved == null && label?.trim() == document.document.label
                        if (!isSame) log.saveLabel(saved, documentId, label?.trim())
                        // Only the title changes: no need to index the pages again.
                        val firstPage = database.parts().partsOf(documentId).firstOrNull()
                        database.refresh(documentId, current, firstPage?.id)
                        Outcome.Success(log.action)
                    }
                }
            }
        }

        override suspend fun undo(
            documentId: Long,
            element: CorrectedElement?,
        ): Outcome<Boolean, CorrectionError> =
            database.writeSafely(CorrectionError::Storage) {
                val current = rules.current()
                // Everything changed by one action is on the same page.
                val undone = newLog().undo(corrections, documentId, element).firstOrNull()
                if (undone != null) {
                    undone.imageId?.let { database.extractValues(it, current) }
                    val textPart = undone.imageId?.let { database.images().find(it)?.partId }
                    database.refresh(documentId, current, undone.partId ?: textPart)
                }
                Outcome.Success(undone != null)
            }

        override suspend fun rerunOcr(imageIds: Set<Long>): Outcome<Unit, CorrectionError> =
            database
                .writeSafely(CorrectionError::Storage) { Outcome.Success(database.ocrTasks().readAgain(imageIds)) }
                .also { if (it is Outcome.Success) queue.start() }

        private fun newLog() = CorrectionLog(corrections, database.history())

        private suspend fun changeText(
            imageId: Long,
            change: suspend (log: CorrectionLog, documentId: Long, current: CorrectionEntity?) -> Unit,
        ): CorrectionOutcome =
            database.writeSafely(CorrectionError::Storage) {
                val currentRules = rules.current()
                val part = database.images().find(imageId)?.let { database.parts().find(it.partId) }
                if (part == null) {
                    Outcome.Failure(CorrectionError.NotFound)
                } else {
                    val log = newLog()
                    change(log, part.documentId, corrections.textOf(imageId))
                    database.extractValues(imageId, currentRules)
                    database.refresh(part.documentId, currentRules, part.id)
                    Outcome.Success(log.action)
                }
            }
    }

private suspend fun CorrectionLog.undo(
    corrections: CorrectionDao,
    documentId: Long,
    element: CorrectedElement?,
): List<CorrectionState> =
    when (element) {
        null -> undo(documentId, correctionId = null)
        is CorrectedElement.Action -> undoAction(documentId, element.id)
        is CorrectedElement.Value -> undo(documentId, element.id.correctionId)
        is CorrectedElement.Text -> corrections.textOf(element.imageId)?.let { undo(documentId, it.id) }.orEmpty()
        CorrectedElement.Label -> corrections.labelOf(documentId)?.let { undo(documentId, it.id) }.orEmpty()
    }

internal data class DocumentKind(
    val document: DocumentEntity,
    val organization: Organization,
)

internal suspend fun IScanDatabase.loadDocument(id: Long): DocumentKind? {
    val document = documents().find(listOf(id)).firstOrNull() ?: return null
    return categories().find(document.categoryId)?.let { DocumentKind(document, it.category.organization) }
}
