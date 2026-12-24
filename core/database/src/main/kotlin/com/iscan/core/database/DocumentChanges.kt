package com.iscan.core.database

import com.iscan.core.model.BatchChange
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentReference
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageOrigin
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.StoredImage

// Steps of the changes to documents. Call them inside a transaction: a refusal comes before any writing.

internal data class AppliedChange(
    val documentId: Long,
    /** The part that changed, or the last one added. */
    val partId: Long,
    /** Files that the database no longer mentions. */
    val replacedFiles: List<String> = emptyList(),
)

/** Images of a batch, in order, with their common source and the time of the scan. */
internal data class NewImages(
    val images: List<StoredImage>,
    val source: DocumentSource,
    val createdAtMillis: Long,
    /** By name of image; null for a scan. */
    val origins: Map<String, ImageOrigin?> = emptyMap(),
)

internal suspend fun IScanDatabase.apply(
    change: BatchChange,
    new: NewImages,
): Outcome<AppliedChange, DocumentError> =
    when (change) {
        is BatchChange.NewDocument -> createDocument(change, new)
        is BatchChange.AddParts -> addParts(change.documentId, new)
        is BatchChange.AddImage -> addImage(change.partId, new)
        is BatchChange.ReplacePart -> replacePart(change.partId, new)
    }

private suspend fun IScanDatabase.createDocument(
    change: BatchChange.NewDocument,
    new: NewImages,
): Outcome<AppliedChange, DocumentError> {
    val settings = categories().find(change.categoryId)?.toModel()?.settings
    return when {
        settings == null -> {
            Outcome.Failure(DocumentError.CategoryNotFound)
        }

        settings.isExceededBy(new.images.size) -> {
            Outcome.Failure(DocumentError.FaceLimitExceeded(settings.maxFaces, emptyList()))
        }

        else -> {
            val document =
                DocumentEntity(
                    categoryId = change.categoryId,
                    number = counters().next(change.categoryId),
                    label = null,
                    addedAt = new.createdAtMillis,
                    zoneId = change.zoneId,
                    source = new.source,
                )
            val id = documents().insert(document)
            Outcome.Success(AppliedChange(id, insertParts(id, lastPosition = 0, new)))
        }
    }
}

private suspend fun IScanDatabase.addParts(
    documentId: Long,
    new: NewImages,
): Outcome<AppliedChange, DocumentError> {
    val document = documents().find(listOf(documentId)).firstOrNull()
    val settings = document?.let { categories().find(it.categoryId) }?.toModel()?.settings
    val count = parts().partsOf(documentId).size
    return when {
        settings == null -> {
            Outcome.Failure(DocumentError.NotFound)
        }

        settings.isExceededBy(count + new.images.size) -> {
            val reference = listOfNotNull(documents().reference(documentId)?.toModel())
            Outcome.Failure(DocumentError.FaceLimitExceeded(settings.maxFaces, reference))
        }

        else -> {
            Outcome.Success(AppliedChange(documentId, insertParts(documentId, lastPosition = count, new)))
        }
    }
}

private suspend fun IScanDatabase.addImage(
    partId: Long,
    new: NewImages,
): Outcome<AppliedChange, DocumentError> {
    val part = parts().find(partId) ?: return Outcome.Failure(DocumentError.NotFound)
    insertImages(partId, lastPosition = images().imagesOf(partId).size, new)
    return Outcome.Success(AppliedChange(part.documentId, partId))
}

private suspend fun IScanDatabase.replacePart(
    partId: Long,
    new: NewImages,
): Outcome<AppliedChange, DocumentError> {
    val part = parts().find(partId) ?: return Outcome.Failure(DocumentError.NotFound)
    val replaced = images().imagesOf(partId).map { it.fileName }
    val correctedText = correctedTextOf(partId)
    images().deleteOf(partId)
    val newImageId = insertImages(partId, lastPosition = 0, new)
    keepCorrections(part, correctedText, newImageId)
    return Outcome.Success(AppliedChange(part.documentId, partId, replaced))
}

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

private fun CategorySettings.isExceededBy(partCount: Int) = organization == Organization.FACES && partCount > maxFaces

/** Adds one part per image and returns the last one. */
private suspend fun IScanDatabase.insertParts(
    documentId: Long,
    lastPosition: Int,
    new: NewImages,
): Long =
    new.images
        .mapIndexed { index, image ->
            val partId = parts().insert(PartEntity(documentId = documentId, position = lastPosition + index + 1))
            insertImages(partId, lastPosition = 0, new.copy(images = listOf(image)))
            partId
        }.last()

/** Adds the images to a part and returns the last one. */
private suspend fun IScanDatabase.insertImages(
    partId: Long,
    lastPosition: Int,
    new: NewImages,
): Long =
    new.images
        .mapIndexed { index, image ->
            val origin = new.origins[image.name]
            images().insert(
                ScanImageEntity(
                    partId = partId,
                    position = lastPosition + index + 1,
                    fileName = image.name,
                    widthPx = image.widthPx,
                    heightPx = image.heightPx,
                    source = new.source,
                    originName = origin?.fileName,
                    originDate = origin?.date?.toString(),
                    originSha256 = origin?.sha256,
                ),
            )
        }.last()
