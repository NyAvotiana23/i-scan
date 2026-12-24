package com.iscan.core.ui.testing

import com.iscan.core.model.Category
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.Part
import com.iscan.core.model.ScanImage
import com.iscan.core.model.documentCode
import java.io.File
import java.time.ZonedDateTime

private val ADDED_AT = ZonedDateTime.parse("2026-12-05T14:32:10+01:00")

fun sampleCategory(
    id: Long,
    name: String,
    organization: Organization = Organization.FACES,
    maxFaces: Int = 2,
    usageCount: Int = 0,
    isBuiltIn: Boolean = false,
): Category =
    Category(
        id = id,
        settings =
            CategorySettings(
                name = name,
                organization = organization,
                prefix = name.lowercase(),
                folder = "${name.lowercase()}s",
                maxFaces = maxFaces,
            ),
        isBuiltIn = isBuiltIn,
        isHidden = false,
        documentCount = usageCount,
        usageCount = usageCount,
    )

fun sampleDocument(
    id: Long,
    category: Category,
    partCount: Int = 1,
): Document =
    Document(
        id = id,
        category = category,
        number = id.toInt(),
        code = documentCode(category.settings.prefix, id.toInt()),
        label = null,
        addedAt = ADDED_AT,
        source = DocumentSource.SCAN,
        parts = List(partCount) { index -> samplePart(id, index + 1) },
    )

/** Part identifiers are unique across documents: 101, 102… for document 1. */
private fun samplePart(
    documentId: Long,
    position: Int,
): Part {
    val id = documentId * PARTS_PER_DOCUMENT + position
    val image =
        ScanImage(
            id = id,
            position = 1,
            file = File("$id.jpg"),
            thumbnail = File("$id-small.jpg"),
            widthPx = IMAGE_SIDE,
            heightPx = IMAGE_SIDE,
            source = DocumentSource.SCAN,
            ocrStatus = OcrStatus.PENDING,
        )
    return Part(id = id, position = position, name = null, images = listOf(image))
}

private const val PARTS_PER_DOCUMENT = 100
private const val IMAGE_SIDE = 1_000
