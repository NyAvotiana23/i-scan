package com.iscan.core.model

import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime

enum class ExportContent { FULL_ZIP, ZIP_WITHOUT_IMAGES, CSV, TXT }

/** Which documents are exported. */
sealed interface ExportScope {
    data object All : ExportScope

    data class Categories(
        val ids: Set<Long>,
    ) : ExportScope

    /** Days the documents were added, both included. Null leaves that side open. */
    data class Period(
        val from: LocalDate?,
        val to: LocalDate?,
    ) : ExportScope

    data class Selection(
        val documentIds: Set<Long>,
    ) : ExportScope
}

/** A column of `resultats.csv`. */
sealed interface ExportColumn {
    /** In the order of a CSV by default. The stored value is the constant name: never rename one. */
    enum class Provided : ExportColumn {
        /** Always exported, see [ExportSettingsRepository.setColumns]. */
        DOCUMENT_ID,
        CATEGORY,
        NUMBER,
        ADDED_ON,
        SOURCE,
        LABEL,
        TAGS,
        COMPANY,
        PART,
        EMAILS,
        PHONES,
        WEBSITES,
        SIRET,
        SIREN,
        VAT,
        ADDRESSES,
        SOCIAL_NETWORKS,
        CODES,
        FREE_FIELDS,

        /** One column per face, as many as the export needs. */
        FACE_TEXTS,
        PAGE_TEXT,
        CORRECTED,
        OCR_STATUS,
        PATH,
    }

    /** A personal field. */
    data class Custom(
        val fieldId: Long,
    ) : ExportColumn

    companion object {
        /** Every column: the personal fields come right after the codes. */
        fun defaults(customFieldIds: List<Long>): List<ExportColumn> {
            val (before, after) = Provided.entries.partition { it <= Provided.CODES }
            return before + customFieldIds.map(::Custom) + after
        }
    }
}

/** Everything needed to run an export. */
data class ExportOptions(
    val scope: ExportScope,
    val content: ExportContent,
    /** Null for the default columns, which follow the personal fields. Ignored by [ExportContent.TXT]. */
    val columns: List<ExportColumn>?,
    /** Null for a single ZIP. Ignored without a ZIP. */
    val documentsPerLot: Int?,
    val promptId: Long,
)

/** What an export would contain now. */
data class ExportOverview(
    val documentCount: Int,
    val estimatedBytes: Long,
    /** Documents whose text is still waiting to be read, or being read. */
    val unreadCount: Int,
    /** Categories of these documents. */
    val categoryIds: Set<Long>,
)

sealed interface ExportState {
    data object Idle : ExportState

    /** The export starts by itself once these documents have been read. */
    data class WaitingForOcr(
        val remaining: Int,
    ) : ExportState

    data class Running(
        val imagesDone: Int,
        val imageCount: Int,
    ) : ExportState

    data class Done(
        val result: ExportResult,
        /** The files were saved or shared: closing the result loses nothing. */
        val isDelivered: Boolean = false,
        /** The application was closed while it was saving the files. What it had written was deleted. */
        val isSaveInterrupted: Boolean = false,
    ) : ExportState

    data class Failed(
        val error: ExportError,
    ) : ExportState
}

data class ExportResult(
    /** One file, or one per lot. */
    val files: List<File>,
    val content: ExportContent,
    val documentCount: Int,
    val totalBytes: Long,
    /** Text of the chosen prompt, ready to copy. */
    val prompt: String,
    /** When the user asked for it. */
    val exportedAt: OffsetDateTime,
)

enum class ExportError {
    /** The documents were deleted in the meantime. */
    NO_DOCUMENT,
    NOT_ENOUGH_SPACE,

    /** The files could not be written, or an image could not be read. */
    WRITE_FAILED,

    /** The files of a finished export are no longer in the cache of the phone. */
    FILES_LOST,
}

/** Place chosen by the user with the picker of Android, as a URI. */
sealed interface ExportDestination {
    /** For a single file. */
    data class Document(
        val uri: String,
    ) : ExportDestination

    /** For several lots. */
    data class Folder(
        val uri: String,
    ) : ExportDestination
}
