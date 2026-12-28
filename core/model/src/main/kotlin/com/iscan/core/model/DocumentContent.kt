package com.iscan.core.model

import java.time.Instant

/** Where a value comes from. */
enum class ValueOrigin {
    /** First readable line, proposed as the company. */
    OCR,

    /** Found by a rule or read in a code. */
    RULE,

    /** Typed, chosen or confirmed by the user. Nothing automatic ever replaces it. */
    MANUAL,
}

/** Names a value of a document in the functions of [ValueRepository]. */
sealed interface ValueId {
    /** A value found automatically: it is found again by its content, which survives a new recognition. */
    data class Automatic(
        /** See [FieldSheet.partId]. */
        val partId: Long?,
        val field: FieldRef,
        val key: String,
        /** As shown to the user: this is what a decision applies to, even if the text is read again meanwhile. */
        val value: String,
    ) : ValueId

    data class Corrected(
        val correctionId: Long,
    ) : ValueId
}

data class FieldValue(
    val id: ValueId,
    val value: String,
    val origin: ValueOrigin,
    /** « À vérifier »: a proposed company, or a correction made before the face was scanned again. */
    val needsReview: Boolean,
    /** The format looks wrong. This is only a warning. */
    val isDoubtful: Boolean,
    /** Value found automatically that this one replaces; null when there is none to restore. */
    val original: String?,
    /** Face or page the value comes from, when known. */
    val sourcePartId: Long?,
)

/** An automatic or manual value that the user removed. It can be restored until the document is deleted. */
data class RemovedValue(
    val id: ValueId.Corrected,
    val field: FieldRef,
    val value: String,
)

data class FieldValues(
    val field: FieldRef,
    /** Name chosen by the user for a personal field, null for a built-in one. */
    val customName: String?,
    /** Empty when nothing was found. */
    val values: List<FieldValue>,
)

/** Values of a whole document in faces, or of one page in pages. */
data class FieldSheet(
    /** Null in faces, where values belong to the document. */
    val partId: Long?,
    /** In faces: at most one, proposed from the first readable line. In pages: only what the user added. */
    val companies: List<FieldValue>,
    /** Built-in then personal fields that are on for the category, and any field that has a manual value. */
    val fields: List<FieldValues>,
    /** Free fields, in the order they were added; `FieldValues.field` is a [FieldRef.Free]. */
    val freeFields: List<FieldValues>,
    val removed: List<RemovedValue>,
)

/** Text and codes of one image. [ContentRepository.observeLines] gives the positions. */
data class ImageContent(
    val imageId: Long,
    val status: OcrStatus,
    /** Text read by the engine, null until recognition has run. */
    val originalText: String?,
    /** Text typed by the user, null when it was not corrected. */
    val correctedText: String?,
    /** The face was scanned again after its text was corrected. */
    val needsReview: Boolean,
    val codes: List<DetectedCode>,
) {
    /** Text to show, search and export. */
    val text: String
        get() = correctedText ?: originalText.orEmpty()

    /** See [correctedLines]. */
    val lineTexts: List<String>?
        get() = correctedLines(originalText.orEmpty(), correctedText)
}

data class PartContent(
    val partId: Long,
    /** Starts at 1. */
    val position: Int,
    val images: List<ImageContent>,
    /** What the rules found in the text of the engine and in the codes, whatever was corrected. Without duplicates. */
    val originalValues: Map<FieldRef, List<String>> = emptyMap(),
    /** Last correction still in place on this face or page: its texts, and its values in pages. */
    val correctedAt: Instant? = null,
)

/** What was read on a document, with the corrections of the user. */
data class DocumentContent(
    val documentId: Long,
    /** Same as [Document.label]. */
    val label: String?,
    /** The user typed the label. Only possible in pages: in faces, it follows the company. */
    val isLabelManual: Boolean,
    val parts: List<PartContent>,
    /** One sheet in faces; one per page, in order, in pages. */
    val sheets: List<FieldSheet>,
    val canUndo: Boolean,
    /** Last change made by the user that is still in place, or null. */
    val correctedAt: Instant?,
)

/** Why a correction was refused. Nothing is saved in that case. */
sealed interface CorrectionError {
    /** The document, image or value no longer exists. */
    data object NotFound : CorrectionError

    /** Use [ValueRepository.removeValue] to remove a value. */
    data object EmptyValue : CorrectionError

    /** A free field needs a name. */
    data object EmptyName : CorrectionError

    /** In faces, the label is changed through the company. */
    data object LabelFollowsCompany : CorrectionError

    /** The phone could not save the correction, for example because it is full. */
    data class Storage(
        val cause: StorageError,
    ) : CorrectionError
}
