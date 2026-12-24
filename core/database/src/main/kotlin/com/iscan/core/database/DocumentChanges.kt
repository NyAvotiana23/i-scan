package com.iscan.core.database

import com.iscan.core.model.CategorySettings
import com.iscan.core.model.DocumentReference
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.Organization
import com.iscan.core.model.StoredImage

// Steps shared by the repositories. Call them inside a transaction.

/** Returns those of [documentIds] that are too long for [settings], or null when all of them fit. */
internal suspend fun IScanDatabase.faceLimitExceeded(
    settings: CategorySettings,
    documentIds: Collection<Long>,
): List<DocumentReference>? =
    when (settings.organization) {
        Organization.PAGES -> {
            null
        }

        Organization.FACES -> {
            documents()
                .longerThan(settings.maxFaces, documentIds)
                .map { it.toModel() }
                .takeIf { it.isNotEmpty() }
        }
    }

/** Adds one part per image, after [lastPosition]. */
internal suspend fun IScanDatabase.addParts(
    documentId: Long,
    lastPosition: Int,
    images: List<StoredImage>,
    source: DocumentSource,
) = images.forEachIndexed { index, image ->
    val partId = parts().insert(PartEntity(documentId = documentId, position = lastPosition + index + 1))
    addImage(partId, position = 1, image, source)
}

internal suspend fun IScanDatabase.addImage(
    partId: Long,
    position: Int,
    image: StoredImage,
    source: DocumentSource,
) = images().insert(
    ScanImageEntity(
        partId = partId,
        position = position,
        fileName = image.name,
        widthPx = image.widthPx,
        heightPx = image.heightPx,
        source = source,
    ),
)
