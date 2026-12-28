package com.iscan.core.model

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** Reads the library for the exports, used by the export service only. */
interface ExportStore {
    /** Emits what the documents of [scope] hold, then again whenever they change. */
    fun observeContents(scope: ExportScope): Flow<ExportContents>

    /** Returns the size of the image files, in bytes. */
    suspend fun imageBytes(documentIds: List<Long>): Long

    /** Returns the fields where the user gave a value in one of these documents. */
    suspend fun manualFields(documentIds: List<Long>): Set<FieldRef>

    /**
     * Reads the documents one by one, never the whole library, in the order of [documentIds].
     *
     * Fails with an [IllegalStateException] if one of them no longer exists.
     */
    fun documents(documentIds: List<Long>): Flow<ExportedDocument>
}

/** Totals of an export, known before reading any document. */
data class ExportContents(
    /** By category, then number. */
    val documentIds: List<Long>,
    val categoryIds: Set<Long>,
    /** Documents with a text still waiting to be read, or being read. */
    val unreadCount: Int,
    /** Highest face number, 0 without any document in faces. */
    val maxFaces: Int,
    val imageCount: Int,
    val textBytes: Long,
)

/** A document as it was at one moment, with everything its export needs. */
data class ExportedDocument(
    val document: Document,
    val content: DocumentContent,
    /** By image. An image that was not read is missing. */
    val readings: Map<Long, ImageReading>,
    /** When the user typed the label, in pages only. */
    val labelCorrectedAt: Instant?,
    /** Its tags, see [pathOf]. */
    val tags: List<String> = emptyList(),
)

/** How an image was read. Its text is in [ImageContent]. */
data class ImageReading(
    val engine: String,
    val readAt: Instant,
    val lines: List<TextLine>,
)
