package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/**
 * Scanned documents.
 *
 * Images are copied into private storage before a function returns. A save interrupted after that, or
 * stopped by a full phone, is finished later by [ScanRecovery].
 */
interface DocumentRepository {
    /** Emits the documents of one category, or all of them when [categoryId] is null, newest first. */
    fun observeSummaries(categoryId: Long? = null): Flow<List<DocumentSummary>>

    /** Emits one document, then null once it no longer exists. */
    fun observe(id: Long): Flow<Document?>

    /** Creates a document with one face or page per image; unreadable images are skipped and reported. */
    suspend fun create(
        categoryId: Long,
        images: List<ImageUri>,
        source: DocumentSource = DocumentSource.SCAN,
        batchId: BatchId = BatchId.random(),
    ): Outcome<SavedScan, DocumentError>

    /** Adds one face or page per image at the end; this is how a book session is saved. */
    suspend fun addParts(
        documentId: Long,
        images: List<ImageUri>,
        source: DocumentSource = DocumentSource.SCAN,
        batchId: BatchId = BatchId.random(),
    ): Outcome<SavedScan, DocumentError>

    /** Adds an image to a face or page that did not fit in a single photo. */
    suspend fun addImage(
        partId: Long,
        image: ImageUri,
        source: DocumentSource = DocumentSource.SCAN,
        batchId: BatchId = BatchId.random(),
    ): Outcome<Unit, DocumentError>

    /** Replaces all the images of a face or page with a new scan. */
    suspend fun replacePart(
        partId: Long,
        image: ImageUri,
        source: DocumentSource = DocumentSource.SCAN,
        batchId: BatchId = BatchId.random(),
    ): Outcome<Unit, DocumentError>

    /** Deletes a face or page and closes the gap in the numbering of the others. */
    suspend fun deletePart(partId: Long): Outcome<Unit, DocumentError>

    /** Saves a new order of the faces or pages; [partIds] must list them all. */
    suspend fun reorderParts(
        documentId: Long,
        partIds: List<Long>,
    ): Outcome<Unit, DocumentError>

    /** Moves documents to another category, where each gets a new number; refuses all of them if one is too long. */
    suspend fun changeCategory(
        documentIds: Set<Long>,
        categoryId: Long,
    ): Outcome<Unit, DocumentError>

    /** Deletes documents and their images; their numbers are never given again. */
    suspend fun delete(documentIds: Set<Long>): Outcome<Unit, DocumentError>
}
