package com.iscan.core.export

import com.iscan.core.extraction.DocumentNaming
import com.iscan.core.model.Document
import com.iscan.core.model.ExportedDocument
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldValue
import com.iscan.core.model.ImageContent
import com.iscan.core.model.ImageReading
import com.iscan.core.model.Organization
import com.iscan.core.model.Part
import com.iscan.core.model.PartContent
import com.iscan.core.model.ScanImage
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueOrigin
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

/** Gives an exported document its names, and separates what was read from what the user corrected. */
internal fun ExportedDocument.toExport(labelLength: Int): ExportDocument {
    val settings = document.category.settings
    val slug = DocumentNaming.slug(document.label, labelLength)
    val name = DocumentNaming.documentName(document.addedAt.toLocalDate(), settings.prefix, document.number, slug)
    val isInPages = settings.organization == Organization.PAGES
    val parts = document.parts.map { part -> exportPart(part, name, isInPages) }
    return ExportDocument(
        id = document.code,
        category = settings,
        number = document.number,
        name = name,
        label = slug,
        source = document.source,
        addedAt = document.addedAt.toOffsetDateTime(),
        parts = parts,
        edits = if (isInPages) ExportEdits() else edits(sheet = null, content.parts, content.correctedAt),
        labelModifiedAt = labelCorrectedAt?.takeIf { isInPages }?.inZoneOf(document),
        tags = tags,
    )
}

private fun ExportedDocument.exportPart(
    part: Part,
    documentName: String,
    isInPages: Boolean,
): ExportPart {
    val read = content.parts.first { it.partId == part.id }
    val partName =
        if (isInPages) DocumentNaming.pageName(part.position) else DocumentNaming.faceName(part.position)
    return ExportPart(
        number = part.position,
        images =
            part.images.map { image ->
                val fileName = DocumentNaming.imageFileName(documentName, partName, image.position)
                exportImage(image, read, fileName)
            },
        name = part.name,
        fields = read.originalValues,
        edits = if (isInPages) edits(part.id, listOf(read), read.correctedAt) else ExportEdits(),
    )
}

private fun ExportedDocument.exportImage(
    image: ScanImage,
    part: PartContent,
    fileName: String,
): ExportImage {
    val read = part.images.first { it.imageId == image.id }
    val corrected = read.correctedText
    val correctedAt = part.correctedAt
    val zone = document.addedAt.zone
    return ExportImage(
        number = image.position,
        fileName = fileName,
        source = image.source,
        widthPx = image.widthPx,
        heightPx = image.heightPx,
        ocr = exportOcr(read, readings[image.id], zone),
        codes = read.codes,
        textCorrection =
            if (corrected == null || correctedAt == null) {
                null
            } else {
                ExportTextCorrection(corrected, correctedAt.inZoneOf(document))
            },
        originalFileName = image.origin?.fileName,
        originalDate = image.origin?.date,
        open = { image.file.inputStream() },
    )
}

private fun exportOcr(
    image: ImageContent,
    reading: ImageReading?,
    zone: ZoneId,
): ExportOcr {
    val text = image.originalText?.ifEmpty { null }
    return ExportOcr(
        status = image.status,
        engine = reading?.engine,
        processedAt = reading?.readAt?.atZone(zone)?.toOffsetDateTime(),
        firstLine = text?.let { DocumentNaming.firstReadableLine(listOf(it)) },
        text = text,
        blocks =
            reading
                ?.lines
                .orEmpty()
                .groupBy { it.block }
                .values
                .map(::exportBlock),
    )
}

/** The engine gives a position to each line: a block surrounds its lines. */
private fun exportBlock(lines: List<TextLine>): ExportBlock {
    val x = lines.minOf { it.box.x }
    val y = lines.minOf { it.box.y }
    val confidences = lines.mapNotNull { it.confidence }
    return ExportBlock(
        text = lines.joinToString("\n") { it.text },
        confidence = if (confidences.isEmpty()) null else confidences.average().toFloat(),
        x = x,
        y = y,
        width = lines.maxOf { it.box.x + it.box.width } - x,
        height = lines.maxOf { it.box.y + it.box.height } - y,
    )
}

/** @param sheet the page, or null for a document in faces. */
private fun ExportedDocument.edits(
    sheet: Long?,
    parts: List<PartContent>,
    correctedAt: Instant?,
): ExportEdits {
    val values = content.sheets.first { it.partId == sheet }
    val changed = values.changedFields(parts)
    val hasEdits =
        changed.isNotEmpty() ||
            values.freeFields.isNotEmpty() ||
            values.removed.isNotEmpty() ||
            values.companies.any { it.origin == ValueOrigin.MANUAL }
    return ExportEdits(
        companies = values.companies.map { ExportCompany(it.value, it.origin, toVerify = it.needsReview) },
        fields = changed.mapValues { (_, found) -> found.map { ExportValue(it.value, it.origin) } },
        freeFields =
            values.freeFields.flatMap { free ->
                val name = (free.field as? FieldRef.Free)?.name.orEmpty()
                free.values.map { ExportFreeField(name, it.value) }
            },
        modifiedAt = correctedAt?.takeIf { hasEdits }?.inZoneOf(document),
    )
}

/** Fields where the user did something, and those found again in a corrected text with another result. */
private fun FieldSheet.changedFields(parts: List<PartContent>): Map<FieldRef, List<FieldValue>> {
    val removedFields = removed.map { it.field }.toSet()
    val hasCorrectedText = parts.any { part -> part.images.any { it.correctedText != null } }
    return fields
        .filter { (field, _, values) ->
            val original = parts.flatMap { it.originalValues[field].orEmpty() }.toSet()
            val isFoundAgain = hasCorrectedText && values.map { it.value }.toSet() != original
            isFoundAgain || field in removedFields || values.any { it.origin == ValueOrigin.MANUAL }
        }.associate { it.field to it.values }
}

private fun Instant.inZoneOf(document: Document): OffsetDateTime = atZone(document.addedAt.zone).toOffsetDateTime()
