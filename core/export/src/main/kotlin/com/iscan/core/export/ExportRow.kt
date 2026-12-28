package com.iscan.core.export

import com.iscan.core.model.ExportColumn.Provided
import com.iscan.core.model.FieldRef
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import java.time.OffsetDateTime

private const val PAGE_DIGITS = 3
private const val TO_VERIFY = " (à vérifier)"

/**
 * What one CSV row describes: a whole document in faces, a single page in pages.
 * Every report reads the corrected values from here.
 */
internal class ExportRow(
    val document: ExportDocument,
    val parts: List<ExportPart>,
    val edits: ExportEdits,
) {
    private val images = parts.flatMap { it.images }

    fun companies(): List<String> = edits.companies.map { if (it.toVerify) it.value + TO_VERIFY else it.value }

    fun values(field: FieldRef): List<String> =
        edits.fields[field]?.map { it.value } ?: parts.flatMap { it.fields[field].orEmpty() }.distinct()

    /** Content of a column that is not a field. */
    fun read(column: Provided): String =
        when (column) {
            Provided.DOCUMENT_ID -> document.id
            Provided.CATEGORY -> document.category.name
            Provided.NUMBER -> document.number.toString()
            Provided.ADDED_ON -> document.addedAt.toLocalDate().toString()
            Provided.SOURCE -> document.source.name
            Provided.LABEL -> document.label
            Provided.TAGS -> document.tags.joinValues()
            Provided.PATH -> path()
            else -> readContent(column)
        }

    private fun readContent(column: Provided): String =
        when (column) {
            Provided.COMPANY -> {
                companies().joinValues()
            }

            Provided.PART -> {
                parts.map { document.partKey(it) }.joinValues()
            }

            Provided.CODES -> {
                images
                    .flatMap { it.codes }
                    .map { it.content }
                    .distinct()
                    .joinValues()
            }

            Provided.FREE_FIELDS -> {
                edits.freeFields.map { "${it.name}=${it.value}" }.joinValues()
            }

            Provided.PAGE_TEXT -> {
                if (document.isInPages) parts.single().text() else ""
            }

            Provided.CORRECTED -> {
                if (isCorrected()) "oui" else "non"
            }

            Provided.OCR_STATUS -> {
                OcrStatus.of(images.map { it.ocr.status }).exportName
            }

            else -> {
                error("$column is not a single cell")
            }
        }

    private fun isCorrected(): Boolean =
        document.labelModifiedAt != null || edits.modifiedAt != null || images.any { it.textCorrection != null }

    private fun path(): String = if (document.isInPages) document.partPath(parts.single()) else document.path

    fun modifiedAt(image: ExportImage): OffsetDateTime? =
        listOfNotNull(document.labelModifiedAt, edits.modifiedAt, image.textCorrection?.modifiedAt)
            .maxByOrNull { it.toInstant() }
}

internal val ExportDocument.isInPages get() = category.organization == Organization.PAGES

internal val ExportDocument.path get() = "${category.folder}/$name"

internal fun ExportDocument.rows(): List<ExportRow> =
    if (isInPages) {
        parts.map { ExportRow(this, listOf(it), it.edits) }
    } else {
        listOf(ExportRow(this, parts, edits))
    }

internal fun ExportDocument.partKey(part: ExportPart): String =
    if (isInPages) "page-${part.number.toString().padStart(PAGE_DIGITS, '0')}" else "face-${part.number}"

internal fun ExportDocument.partPath(part: ExportPart): String = "$path/${partKey(part)}"

internal fun ExportDocument.imagePath(
    part: ExportPart,
    image: ExportImage,
): String = "${partPath(part)}/image-${image.number}"

/** Corrected text of the images, in order. */
internal fun ExportPart.text(): String =
    images
        .mapNotNull { it.textCorrection?.text ?: it.ocr.text }
        .filter { it.isNotBlank() }
        .joinToString("\n")
