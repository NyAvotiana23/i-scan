package com.iscan.core.database

import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.ZonedDateTime
import javax.inject.Inject

internal class RoomDocumentRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val store: ImageStore,
        private val transaction: ImageTransaction,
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
        }

        override suspend fun create(
            categoryId: Long,
            images: List<ImageUri>,
            source: DocumentSource,
        ): Outcome<Long, DocumentError> {
            if (images.isEmpty()) return Outcome.Failure(DocumentError.NoImage)
            return transaction.save(images) { stored ->
                val settings =
                    categories.find(categoryId)?.toModel()?.settings
                        ?: return@save Outcome.Failure(DocumentError.CategoryNotFound)
                if (settings.organization == Organization.FACES && stored.size > settings.maxFaces) {
                    return@save Outcome.Failure(DocumentError.FaceLimitExceeded(settings.maxFaces, emptyList()))
                }
                val now = ZonedDateTime.now()
                val id =
                    documents.insert(
                        DocumentEntity(
                            categoryId = categoryId,
                            number = counters.next(categoryId),
                            label = null,
                            addedAt = now.toInstant().toEpochMilli(),
                            zoneId = now.zone.id,
                            source = source,
                        ),
                    )
                database.addParts(id, lastPosition = 0, stored, source)
                Outcome.Success(id)
            }
        }

        override suspend fun addParts(
            documentId: Long,
            images: List<ImageUri>,
            source: DocumentSource,
        ): Outcome<Unit, DocumentError> {
            if (images.isEmpty()) return Outcome.Failure(DocumentError.NoImage)
            return transaction.save(images) { stored ->
                val document = documents.find(listOf(documentId)).firstOrNull()
                val settings =
                    document?.let { categories.find(it.categoryId) }?.toModel()?.settings
                        ?: return@save Outcome.Failure(DocumentError.NotFound)
                val count = parts.partsOf(documentId).size
                if (settings.organization == Organization.FACES && count + stored.size > settings.maxFaces) {
                    val reference = listOfNotNull(documents.reference(documentId)?.toModel())
                    return@save Outcome.Failure(DocumentError.FaceLimitExceeded(settings.maxFaces, reference))
                }
                database.addParts(documentId, lastPosition = count, stored, source)
                Outcome.Success(Unit)
            }
        }

        override suspend fun addImage(
            partId: Long,
            image: ImageUri,
            source: DocumentSource,
        ): Outcome<Unit, DocumentError> =
            transaction.save(listOf(image)) { stored ->
                parts.find(partId) ?: return@save Outcome.Failure(DocumentError.NotFound)
                database.addImage(partId, position = images.imagesOf(partId).size + 1, stored.single(), source)
                Outcome.Success(Unit)
            }

        override suspend fun replacePart(
            partId: Long,
            image: ImageUri,
            source: DocumentSource,
        ): Outcome<Unit, DocumentError> {
            var replaced = emptyList<String>()
            val result =
                transaction.save(listOf(image)) { stored ->
                    parts.find(partId) ?: return@save Outcome.Failure(DocumentError.NotFound)
                    replaced = images.imagesOf(partId).map { it.fileName }
                    images.deleteOf(partId)
                    database.addImage(partId, position = 1, stored.single(), source)
                    Outcome.Success(Unit)
                }
            if (result is Outcome.Success) store.delete(replaced)
            return result
        }

        override suspend fun deletePart(partId: Long): Outcome<Unit, DocumentError> =
            transaction.change {
                val part = parts.find(partId) ?: return@change Outcome.Failure(DocumentError.NotFound)
                val others = parts.partsOf(part.documentId).filter { it.id != partId }
                if (others.isEmpty()) return@change Outcome.Failure(DocumentError.LastPart)
                val files = images.imagesOf(partId).map { it.fileName }
                parts.delete(partId)
                others.forEachIndexed { index, other -> parts.setPosition(other.id, index + 1) }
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
                moved.forEach { documents.move(it.id, categoryId, counters.next(categoryId)) }
                Outcome.Success(emptyList())
            }

        override suspend fun delete(documentIds: Set<Long>) {
            transaction.change {
                val files = images.fileNamesOf(documentIds)
                documents.delete(documentIds)
                Outcome.Success(files)
            }
        }
    }
