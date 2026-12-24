package com.iscan.core.database

import com.iscan.core.model.Category
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentReference
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.ImageOrigin
import com.iscan.core.model.ImageStore
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.Part
import com.iscan.core.model.ScanImage
import com.iscan.core.model.documentCode
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

internal fun DocumentSummaryRow.toModel(store: ImageStore): DocumentSummary =
    DocumentSummary(
        id = id,
        categoryId = categoryId,
        code = documentCode(prefix, number),
        label = label,
        addedAt = dateOf(addedAt, zoneId),
        ocrStatus =
            OcrStatus.of(
                statuses
                    .orEmpty()
                    .split(',')
                    .filter(String::isNotEmpty)
                    .map(OcrStatus::valueOf),
            ),
        partCount = partCount,
        thumbnail = firstFile?.let(store::thumbnailFile),
    )

internal fun DocumentWithParts.toModel(
    category: Category,
    store: ImageStore,
): Document =
    Document(
        id = document.id,
        category = category,
        number = document.number,
        code = documentCode(category.settings.prefix, document.number),
        label = document.label,
        addedAt = dateOf(document.addedAt, document.zoneId),
        source = document.source,
        parts = parts.sortedBy { it.part.position }.map { it.toModel(category.settings, store) },
    )

private fun PartWithImages.toModel(
    settings: CategorySettings,
    store: ImageStore,
): Part {
    val name =
        settings.faceNames
            .getOrNull(part.position - 1)
            ?.takeIf { settings.organization == Organization.FACES && it.isNotBlank() }
    return Part(
        id = part.id,
        position = part.position,
        name = name,
        images = images.sortedBy { it.position }.map { it.toModel(store) },
    )
}

private fun ScanImageEntity.toModel(store: ImageStore): ScanImage =
    ScanImage(
        id = id,
        position = position,
        file = store.imageFile(fileName),
        thumbnail = store.thumbnailFile(fileName),
        widthPx = widthPx,
        heightPx = heightPx,
        source = source,
        ocrStatus = ocrStatus,
        origin = origin(),
    )

private fun ScanImageEntity.origin(): ImageOrigin? =
    if (originName == null || originSha256 == null) {
        null
    } else {
        ImageOrigin(originName, originDate?.let(OffsetDateTime::parse), originSha256)
    }

internal fun DocumentReferenceRow.toModel() = DocumentReference(id, documentCode(prefix, number))

internal fun dateOf(
    epochMillis: Long,
    zoneId: String,
): ZonedDateTime = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.of(zoneId))
