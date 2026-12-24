package com.iscan.core.ui.testing

import com.iscan.core.model.BatchId
import com.iscan.core.model.Category
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.SavedScan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Keeps documents in memory. Refuses what [refusal] says, and otherwise accepts everything. */
class FakeDocumentRepository(
    vararg documents: Document,
    private val categories: List<Category> = emptyList(),
) : DocumentRepository {
    val all = MutableStateFlow(documents.toList())
    var refusal: DocumentError? = null

    /** Positions reported as unreadable by the next saves. */
    var missingImages = emptyList<Int>()

    /** Identifiers of the successful saves, oldest first. */
    val batches = mutableListOf<BatchId>()

    /** Changes received that this fake only records, such as `replacePart 101`. */
    val calls = mutableListOf<String>()

    override fun observeSummaries(categoryId: Long?): Flow<List<DocumentSummary>> =
        all.map { list ->
            list.filter { categoryId == null || it.category.id == categoryId }.map { it.toSummary() }.reversed()
        }

    override fun observe(id: Long): Flow<Document?> = all.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun create(
        categoryId: Long,
        images: List<ImageUri>,
        source: DocumentSource,
        batchId: BatchId,
    ): Outcome<SavedScan, DocumentError> =
        unlessRefused {
            val id = all.value.size + 1L
            all.update { it + sampleDocument(id, categories.first { it.id == categoryId }, images.size) }
            batches += batchId
            SavedScan(id, missingImages)
        }

    override suspend fun addParts(
        documentId: Long,
        images: List<ImageUri>,
        source: DocumentSource,
        batchId: BatchId,
    ): Outcome<SavedScan, DocumentError> =
        unlessRefused {
            change(documentId) { sampleDocument(it.id, it.category, it.parts.size + images.size) }
            batches += batchId
            SavedScan(documentId, missingImages)
        }

    override suspend fun addImage(
        partId: Long,
        image: ImageUri,
        source: DocumentSource,
        batchId: BatchId,
    ): Outcome<Unit, DocumentError> = unlessRefused { calls += "addImage $partId" }

    override suspend fun replacePart(
        partId: Long,
        image: ImageUri,
        source: DocumentSource,
        batchId: BatchId,
    ): Outcome<Unit, DocumentError> = unlessRefused { calls += "replacePart $partId" }

    override suspend fun deletePart(partId: Long): Outcome<Unit, DocumentError> =
        unlessRefused {
            all.update { list -> list.map { d -> d.copy(parts = d.parts.filterNot { it.id == partId }) } }
        }

    override suspend fun reorderParts(
        documentId: Long,
        partIds: List<Long>,
    ): Outcome<Unit, DocumentError> =
        unlessRefused {
            change(documentId) { document -> document.copy(parts = document.parts.sortedBy { partIds.indexOf(it.id) }) }
        }

    override suspend fun changeCategory(
        documentIds: Set<Long>,
        categoryId: Long,
    ): Outcome<Unit, DocumentError> =
        unlessRefused {
            val category = categories.first { it.id == categoryId }
            documentIds.forEach { id -> change(id) { it.copy(category = category) } }
        }

    override suspend fun delete(documentIds: Set<Long>): Outcome<Unit, DocumentError> =
        unlessRefused { all.update { list -> list.filterNot { it.id in documentIds } } }

    private fun change(
        id: Long,
        transform: (Document) -> Document,
    ) = all.update { list -> list.map { if (it.id == id) transform(it) else it } }

    private fun <T> unlessRefused(action: () -> T): Outcome<T, DocumentError> =
        refusal?.let { Outcome.Failure(it) } ?: Outcome.Success(action())
}

private fun Document.toSummary() =
    DocumentSummary(
        id = id,
        categoryId = category.id,
        code = code,
        label = label,
        addedAt = addedAt,
        ocrStatus = ocrStatus,
        partCount = parts.size,
        thumbnail =
            parts
                .firstOrNull()
                ?.images
                ?.firstOrNull()
                ?.thumbnail,
    )
