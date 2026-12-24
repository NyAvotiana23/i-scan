package com.iscan.core.export

import java.io.InputStream
import java.time.OffsetDateTime

private val SAFE_NAME = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]*")

enum class ExportOrganization { FACES, PAGES }

enum class ExportSource { SCAN, IMPORT }

/** Declared by priority: the status of a document is the first one found among its images. */
enum class ExportOcrStatus { ERREUR, EN_COURS, EN_ATTENTE, TERMINE, SANS_TEXTE }

enum class ExportOrigin { OCR, REGLE, MANUEL }

/** @property maxFaces null when the category is organised in pages. */
data class ExportCategory(
    val name: String,
    val prefix: String,
    val folder: String,
    val organization: ExportOrganization,
    val maxFaces: Int?,
) {
    init {
        requireSafeName(folder)
    }
}

/**
 * One document, with everything its export needs except the image bytes.
 *
 * @property id readable identifier, such as `flyer-001`.
 * @property name folder name, such as `20261205_flyer-001_boulangerie-martin`.
 * @property label the last part of [name], already corrected if the user changed it.
 * @property source how the document was created. An image may differ, see [ExportImage.source].
 * @property edits used when the category is organised in faces. In pages, each part has its own.
 * @property labelModifiedAt when the user typed [label], in pages only: in faces it follows the company.
 */
data class ExportDocument(
    val id: String,
    val category: ExportCategory,
    val number: Int,
    val name: String,
    val label: String,
    val source: ExportSource,
    val addedAt: OffsetDateTime,
    val parts: List<ExportPart>,
    val edits: ExportEdits = ExportEdits(),
    val labelModifiedAt: OffsetDateTime? = null,
) {
    init {
        requireSafeName(name)
        if (category.organization == ExportOrganization.PAGES) {
            require(edits == ExportEdits()) { "In pages, corrections belong to each page" }
        } else {
            require(parts.all { it.edits == ExportEdits() }) { "In faces, corrections belong to the document" }
            require(labelModifiedAt == null) { "In faces, the label follows the company" }
        }
    }
}

/** @property name name given to the face by the category, such as `Recto`. */
data class ExportPart(
    val number: Int,
    val images: List<ExportImage>,
    val name: String? = null,
    val edits: ExportEdits = ExportEdits(),
)

/**
 * @property source `SCAN` for an imported face that was scanned again.
 * @property fields values found in the original OCR text, never the corrected ones.
 * @property customFields same, by [ExportCustomField.key].
 * @property open opens the JPEG. Called once, only when the export contains images.
 */
data class ExportImage(
    val number: Int,
    val fileName: String,
    val source: ExportSource,
    val widthPx: Int,
    val heightPx: Int,
    val ocr: ExportOcr,
    val codes: List<ExportCode> = emptyList(),
    val fields: Map<ExportField, List<String>> = emptyMap(),
    val customFields: Map<String, List<String>> = emptyMap(),
    val textCorrection: ExportTextCorrection? = null,
    val originalFileName: String? = null,
    val originalDate: OffsetDateTime? = null,
    val open: () -> InputStream,
) {
    init {
        requireSafeName(fileName)
    }
}

/** The untouched OCR result. Everything but [status] is null until the OCR has run. */
data class ExportOcr(
    val status: ExportOcrStatus,
    val engine: String? = null,
    val processedAt: OffsetDateTime? = null,
    val firstLine: String? = null,
    val text: String? = null,
    val blocks: List<ExportBlock> = emptyList(),
)

/** Position and size are relative to the image, from 0 to 1. */
data class ExportBlock(
    val text: String,
    val confidence: Float?,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

data class ExportCode(
    val format: String,
    val content: String,
)

data class ExportTextCorrection(
    val text: String,
    val modifiedAt: OffsetDateTime,
)

/**
 * What belongs to a whole document in faces, or to one page in pages.
 *
 * @property fields final values of the fields that differ from the original ones. An empty list means
 * that the user removed every value.
 * @property customFields same, by [ExportCustomField.key].
 * @property modifiedAt last change: a manual one, a confirmed or removed company, or values found again in a
 * corrected text. Null if there is none.
 */
data class ExportEdits(
    val companies: List<ExportCompany> = emptyList(),
    val fields: Map<ExportField, List<ExportValue>> = emptyMap(),
    val customFields: Map<String, List<ExportValue>> = emptyMap(),
    val freeFields: List<ExportFreeField> = emptyList(),
    val modifiedAt: OffsetDateTime? = null,
) {
    init {
        val hasChanges =
            fields.isNotEmpty() ||
                customFields.isNotEmpty() ||
                freeFields.isNotEmpty() ||
                companies.any { it.origin == ExportOrigin.MANUEL }
        require(modifiedAt != null || !hasChanges) { "Corrections need a date" }
    }
}

data class ExportCompany(
    val value: String,
    val origin: ExportOrigin,
    val toVerify: Boolean,
)

data class ExportValue(
    val value: String,
    val origin: ExportOrigin,
)

data class ExportFreeField(
    val name: String,
    val value: String,
)

/** Names become ZIP paths: a separator or `..` could write outside the folder where it is extracted. */
private fun requireSafeName(name: String) {
    require(SAFE_NAME.matches(name)) { "Unsafe name in an export path" }
}
