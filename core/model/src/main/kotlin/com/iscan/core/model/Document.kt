package com.iscan.core.model

import java.io.File
import java.time.ZonedDateTime

/** Where the images of a document come from. */
enum class DocumentSource { SCAN, IMPORT }

/** Progress of text recognition, for one image or for a whole document. */
enum class OcrStatus {
    PENDING,
    RUNNING,
    DONE,
    NO_TEXT,
    ERROR,
    ;

    companion object {
        private val PRIORITY = listOf(ERROR, RUNNING, PENDING, DONE, NO_TEXT)

        /** Returns the status of a document from those of its images. */
        fun of(images: Collection<OcrStatus>): OcrStatus = PRIORITY.firstOrNull { it in images } ?: PENDING
    }
}

/** Names a document in a message, without loading it. */
data class DocumentReference(
    val id: Long,
    /** Readable code, such as `flyer-001`. */
    val code: String,
)

/** One line of the library. */
data class DocumentSummary(
    val id: Long,
    val categoryId: Long,
    val code: String,
    /** First readable line, or null until text recognition has found one. */
    val label: String?,
    /** In the time zone of the phone when the document was added. */
    val addedAt: ZonedDateTime,
    val ocrStatus: OcrStatus,
    val partCount: Int,
    /** Null only if the document has lost its images. */
    val thumbnail: File?,
)

data class Document(
    val id: Long,
    val category: Category,
    val number: Int,
    val code: String,
    val label: String?,
    val addedAt: ZonedDateTime,
    /** How the document was created; each image has its own source. */
    val source: DocumentSource,
    /** Faces or pages, in order. */
    val parts: List<Part>,
) {
    val ocrStatus: OcrStatus
        get() = OcrStatus.of(parts.flatMap { it.images }.map { it.ocrStatus })

    /** How many parts the scanner may add now; zero when the document is full. */
    val scanLimit: Int
        get() =
            when (category.settings.organization) {
                Organization.FACES -> (category.settings.maxFaces - parts.size).coerceAtLeast(0)
                Organization.PAGES -> category.settings.pagesPerSession
            }
}

/** A face or a page. */
data class Part(
    val id: Long,
    /** Starts at 1. */
    val position: Int,
    /** Name chosen in the category for this face, if any. */
    val name: String?,
    /** Usually one; more when a face was too large for a single photo. */
    val images: List<ScanImage>,
)

data class ScanImage(
    val id: Long,
    /** Starts at 1 in its part. */
    val position: Int,
    val file: File,
    val thumbnail: File,
    val widthPx: Int,
    val heightPx: Int,
    /** A face of an imported document can be scanned again: its image is then a scan. */
    val source: DocumentSource,
    val ocrStatus: OcrStatus,
    /** Null for a scan. */
    val origin: ImageOrigin? = null,
)

private const val CODE_DIGITS = 3

/** Builds the readable code of a document, such as `flyer-001`. */
fun documentCode(
    prefix: String,
    number: Int,
): String = "$prefix-${number.toString().padStart(CODE_DIGITS, '0')}"

/** A successful save. */
data class SavedScan(
    val documentId: Long,
    /** Positions of the unreadable images among those received, starting at 1. The others are saved. */
    val missingImages: List<Int> = emptyList(),
)

/** Why a change to a document was refused. The document is unchanged in that case. */
sealed interface DocumentError {
    data object CategoryNotFound : DocumentError

    /** The document, face or page no longer exists. */
    data object NotFound : DocumentError

    data object NoImage : DocumentError

    /** [documents] is empty when the refused document was never created. */
    data class FaceLimitExceeded(
        val limit: Int,
        val documents: List<DocumentReference>,
    ) : DocumentError

    /** A document keeps at least one face or page: delete the document instead. */
    data object LastPart : DocumentError

    /** The requested order does not list exactly the current parts. */
    data object OrderOutdated : DocumentError

    data class Storage(
        val cause: StorageError,
        /** Set when the images are kept on the phone: [ScanRecovery] can try again. */
        val pendingBatch: BatchId? = null,
        /** Positions of the unreadable images, starting at 1, when the document needed all of them. */
        val missingImages: List<Int> = emptyList(),
    ) : DocumentError
}
