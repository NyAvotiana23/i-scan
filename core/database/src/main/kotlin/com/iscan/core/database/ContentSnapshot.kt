package com.iscan.core.database

import com.iscan.core.extraction.DocumentNaming
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization

/** Everything saved about the content of a document, or of one of its pages, at one moment. */
internal data class ContentSnapshot(
    val document: DocumentEntity,
    val organization: Organization,
    /** In order; a single one when only a page was asked. */
    val parts: List<PartWithImages>,
    /** By image, like [codes] and [values]. */
    val results: Map<Long, OcrResultEntity>,
    val codes: Map<Long, List<DetectedCodeEntity>>,
    val values: Map<Long, List<ExtractedFieldEntity>>,
    /** Of the whole document, in the order they were added. */
    val corrections: List<CorrectionEntity>,
    /** Fields that are off for the category, see [storageKey]. */
    val disabledFields: Set<String>,
    val hasHistory: Boolean,
) {
    private val texts = corrections.filter { it.state.field == TEXT_FIELD }.associateBy { it.state.imageId }

    val label: CorrectionEntity? = corrections.firstOrNull { it.state.field == LABEL_FIELD }

    /** Corrected or original text of each image. */
    fun texts(): List<String> =
        parts.flatMap { it.images }.mapNotNull { texts[it.id]?.state?.value ?: results[it.id]?.text }

    fun textCorrection(imageId: Long): CorrectionEntity? = texts[imageId]

    /** Pages that have their own values, or null for the document itself. */
    fun scopes(): List<Long?> = if (organization == Organization.FACES) listOf(null) else parts.map { it.part.id }

    fun correctionsOf(
        scope: Long?,
        field: String,
    ): List<CorrectionEntity> = corrections.filter { it.state.partId == scope && it.state.field == field }

    /** Values found in the corrected text of each image, or in the original one. */
    fun automaticValues(
        scope: Long?,
        field: String,
    ): List<AutomaticValue> =
        parts.filter { scope == null || it.part.id == scope }.flatMap { part ->
            part.images.flatMap { image ->
                val isCorrected = image.id in texts
                values[image.id]
                    .orEmpty()
                    .filter { it.field == field && it.isFromCorrection == isCorrected }
                    .map { AutomaticValue(it.raw, it.valueKey, part.part.id) }
            }
        }

    /** Company proposed for a document in faces until the user decides. */
    fun proposedCompany(): AutomaticValue? =
        document.autoLabel?.let { AutomaticValue(it, key = searchable(it), partId = null) }

    fun merged(
        scope: Long?,
        field: String,
    ): List<MergedValue> {
        val automatic = if (field in disabledFields) emptyList() else automaticValues(scope, field)
        return mergeValues(automatic, correctionsOf(scope, field))
    }
}

/** Loads the content of a document, limited to one part when [partId] is not null. Call it in a transaction. */
internal suspend fun IScanDatabase.loadContent(
    documentId: Long,
    partId: Long? = null,
): ContentSnapshot? {
    val (document, organization) = loadDocument(documentId) ?: return null
    val parts = parts().partsOf(documentId).filter { partId == null || it.id == partId }
    val reading = reading()
    return ContentSnapshot(
        document = document,
        organization = organization,
        parts = parts.map { PartWithImages(it, images().imagesOf(it.id)) },
        results = reading.results(documentId, partId).associateBy { it.imageId },
        codes = reading.codes(documentId, partId).groupBy { it.imageId },
        values = reading.values(documentId, partId).groupBy { it.imageId },
        corrections = corrections().of(documentId),
        disabledFields = fields().disabled(document.categoryId).toSet(),
        hasHistory = history().isPresent(documentId),
    )
}

/** State of one image in the search for the first readable line. */
internal data class LabelSource(
    val status: OcrStatus,
    /** Corrected or original text, null while there is none. */
    val text: String?,
)

/**
 * First readable line of the images, in order.
 *
 * An image not read yet could hold it: until then the answer stays [current], so that a face scanned again does not
 * rename the document twice.
 */
internal suspend fun automaticLabel(
    current: String?,
    images: List<suspend () -> LabelSource>,
): String? {
    for (load in images) {
        val (status, text) = load()
        val line = text?.let { DocumentNaming.firstReadableLine(listOf(it)) }
        val isWaiting = text == null && (status == OcrStatus.PENDING || status == OcrStatus.RUNNING)
        if (line != null || isWaiting) return line ?: current
    }
    return null
}
