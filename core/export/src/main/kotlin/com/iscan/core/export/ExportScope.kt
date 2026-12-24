package com.iscan.core.export

import java.time.OffsetDateTime

private const val PAGE_DIGITS = 3
private const val TO_VERIFY = " (à vérifier)"

/**
 * What one CSV row describes: a whole document in faces, a single page in pages.
 * Every report reads the corrected values from here.
 */
internal class ExportScope(
    val document: ExportDocument,
    val parts: List<ExportPart>,
    val edits: ExportEdits,
) {
    private val images = parts.flatMap { it.images }

    fun companies(): List<String> = edits.companies.map { if (it.toVerify) it.value + TO_VERIFY else it.value }

    fun codes(): List<String> = images.flatMap { it.codes }.map { it.content }.distinct()

    fun values(field: ExportField): List<String> =
        edits.fields[field]?.map { it.value } ?: images.flatMap { it.fields[field].orEmpty() }.distinct()

    fun values(field: ExportCustomField): List<String> =
        edits.customFields[field.key]?.map { it.value }
            ?: images.flatMap { it.customFields[field.key].orEmpty() }.distinct()

    fun pageText(): String = if (document.isInPages) parts.single().text() else ""

    fun isCorrected(): Boolean =
        document.labelModifiedAt != null || edits.modifiedAt != null || images.any { it.textCorrection != null }

    fun ocrStatus(): ExportOcrStatus = images.minOfOrNull { it.ocr.status } ?: ExportOcrStatus.EN_ATTENTE

    fun path(): String = if (document.isInPages) document.partPath(parts.single()) else document.path

    fun modifiedAt(image: ExportImage): OffsetDateTime? =
        listOfNotNull(document.labelModifiedAt, edits.modifiedAt, image.textCorrection?.modifiedAt)
            .maxByOrNull { it.toInstant() }
}

internal val ExportDocument.isInPages get() = category.organization == ExportOrganization.PAGES

internal val ExportDocument.path get() = "${category.folder}/$name"

internal fun ExportDocument.scopes(): List<ExportScope> =
    if (isInPages) {
        parts.map { ExportScope(this, listOf(it), it.edits) }
    } else {
        listOf(ExportScope(this, parts, edits))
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
