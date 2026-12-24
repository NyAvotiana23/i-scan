package com.iscan.core.database

import android.content.Context
import com.iscan.core.model.BatchChange
import com.iscan.core.model.BatchId
import com.iscan.core.model.BatchImage
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.SavedScan
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

internal class RoomDocumentRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val store: ImageStore,
        private val transaction: ImageTransaction,
        private val rules: RulesProvider,
        @param:ApplicationContext private val context: Context,
    ) : DocumentRepository {
        private val categories = database.categories()
        private val counters = database.counters()
        private val documents = database.documents()
        private val parts = database.parts()
        private val images = database.images()

        override fun observeSummaries(categoryId: Long?): Flow<List<DocumentSummary>> =
            documents
                .observeSummaries(categoryId)
                .distinctUntilChanged()
                .map { rows -> rows.map { it.toModel(store) } }
                .flowOn(Dispatchers.Default)

        @OptIn(ExperimentalCoroutinesApi::class)
        override fun observe(id: Long): Flow<Document?> {
            val rows = documents.observe(id).distinctUntilChanged()
            return rows
                .map { it?.document?.categoryId }
                .distinctUntilChanged()
                .flatMapLatest { categoryId ->
                    if (categoryId == null) {
                        flowOf(null)
                    } else {
                        // Skips the moment when a moved document would be shown with its former category.
                        val current = rows.filter { it == null || it.document.categoryId == categoryId }
                        combine(current, categories.observe(categoryId)) { row, category ->
                            category?.toModel()?.let { row?.toModel(it, store) }
                        }
                    }
                }.distinctUntilChanged()
                .flowOn(Dispatchers.Default)
        }

        override suspend fun create(
            categoryId: Long,
            images: List<ImageUri>,
            source: DocumentSource,
            batchId: BatchId,
        ): Outcome<SavedScan, DocumentError> {
            val change = BatchChange.NewDocument(categoryId, ZoneId.systemDefault().id)
            return transaction.save(batchOf(batchId, change, images, source))
        }

        override suspend fun addParts(
            documentId: Long,
            images: List<ImageUri>,
            source: DocumentSource,
            batchId: BatchId,
        ): Outcome<SavedScan, DocumentError> =
            transaction.save(batchOf(batchId, BatchChange.AddParts(documentId), images, source))

        override suspend fun addImage(
            partId: Long,
            image: ImageUri,
            source: DocumentSource,
            batchId: BatchId,
        ): Outcome<Unit, DocumentError> =
            transaction.save(batchOf(batchId, BatchChange.AddImage(partId), listOf(image), source)).withoutValue()

        override suspend fun replacePart(
            partId: Long,
            image: ImageUri,
            source: DocumentSource,
            batchId: BatchId,
        ): Outcome<Unit, DocumentError> =
            transaction.save(batchOf(batchId, BatchChange.ReplacePart(partId), listOf(image), source)).withoutValue()

        override suspend fun deletePart(partId: Long): Outcome<Unit, DocumentError> =
            transaction.change {
                val part = parts.find(partId) ?: return@change Outcome.Failure(DocumentError.NotFound)
                val others = parts.partsOf(part.documentId).filter { it.id != partId }
                if (others.isEmpty()) return@change Outcome.Failure(DocumentError.LastPart)
                val files = images.imagesOf(partId).map { it.fileName }
                // In faces, what was corrected from this face stays on the document.
                database.corrections().markForReview(part.documentId, partId)
                database.history().clear(part.documentId)
                parts.delete(partId)
                others.forEachIndexed { index, other -> parts.setPosition(other.id, index + 1) }
                database.refresh(part.documentId, rules.current(), others.first().id)
                Outcome.Success(files)
            }

        override suspend fun reorderParts(
            documentId: Long,
            partIds: List<Long>,
        ): Outcome<Unit, DocumentError> =
            transaction.change {
                val current = parts.partsOf(documentId).map { it.id }
                if (current.isEmpty()) return@change Outcome.Failure(DocumentError.NotFound)
                if (current.sorted() != partIds.sorted()) return@change Outcome.Failure(DocumentError.OrderOutdated)
                partIds.forEachIndexed { index, id -> parts.setPosition(id, index + 1) }
                database.refresh(documentId, rules.current(), partIds.first())
                Outcome.Success(emptyList())
            }

        override suspend fun changeCategory(
            documentIds: Set<Long>,
            categoryId: Long,
        ): Outcome<Unit, DocumentError> =
            transaction.change {
                val settings =
                    categories.find(categoryId)?.toModel()?.settings
                        ?: return@change Outcome.Failure(DocumentError.CategoryNotFound)
                val found = documents.find(documentIds)
                if (found.size != documentIds.size) return@change Outcome.Failure(DocumentError.NotFound)
                // A document already there keeps its number.
                val moved = found.filter { it.categoryId != categoryId }
                database.faceLimitExceeded(settings, moved.map { it.id })?.let {
                    return@change Outcome.Failure(DocumentError.FaceLimitExceeded(settings.maxFaces, it))
                }
                val currentRules = rules.current()
                moved.forEach { document ->
                    val before = database.loadContent(document.id)
                    documents.move(document.id, categoryId, counters.next(categoryId))
                    if (before != null) {
                        database.moveCorrections(before, settings.organization) { rank ->
                            context.getString(R.string.extra_company_name, rank)
                        }
                    }
                    database.search().deleteAll(document.id)
                    database.refresh(document.id, currentRules)
                }
                Outcome.Success(emptyList())
            }

        override suspend fun delete(documentIds: Set<Long>): Outcome<Unit, DocumentError> =
            transaction.change {
                val files = images.fileNamesOf(documentIds)
                documents.delete(documentIds)
                Outcome.Success(files)
            }
    }

private fun batchOf(
    id: BatchId,
    change: BatchChange,
    images: List<ImageUri>,
    source: DocumentSource,
) = ImageBatch(
    id = id,
    createdAtMillis = System.currentTimeMillis(),
    change = change,
    source = source,
    images = images.map { BatchImage(uri = it.value, name = "${UUID.randomUUID()}.jpg") },
)

private fun Outcome<SavedScan, DocumentError>.withoutValue(): Outcome<Unit, DocumentError> =
    when (this) {
        is Outcome.Success -> Outcome.Success(Unit)
        is Outcome.Failure -> this
    }
