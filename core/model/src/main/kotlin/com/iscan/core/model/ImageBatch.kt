package com.iscan.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

private val VALID_BATCH_ID = Regex("[A-Za-z0-9-]{1,64}")

/** Identifies one save. Saving twice with the same identifier gives the first result again, not a duplicate. */
@JvmInline
@Serializable
value class BatchId(
    val value: String,
) {
    init {
        // It names a folder.
        require(VALID_BATCH_ID.matches(value)) { "Invalid batch identifier" }
    }

    companion object {
        fun random() = BatchId(UUID.randomUUID().toString())
    }
}

/** What the images of a batch must become. Written to disk: never rename a [SerialName]. */
@Serializable
sealed interface BatchChange {
    @Serializable
    @SerialName("new_document")
    data class NewDocument(
        val categoryId: Long,
        val zoneId: String,
        /** Set when the document belongs to an import, which then finishes the batch itself. */
        val importId: String? = null,
    ) : BatchChange

    @Serializable
    @SerialName("add_parts")
    data class AddParts(
        val documentId: Long,
    ) : BatchChange

    @Serializable
    @SerialName("add_image")
    data class AddImage(
        val partId: Long,
    ) : BatchChange

    @Serializable
    @SerialName("replace_part")
    data class ReplacePart(
        val partId: Long,
    ) : BatchChange
}

@Serializable
data class BatchImage(
    val uri: String,
    /** Technical name that the image will keep in private storage. */
    val name: String,
    /** Null for a scan. */
    val origin: ImageOrigin? = null,
)

/** Everything needed to finish a save after the application was killed. */
@Serializable
data class ImageBatch(
    val id: BatchId,
    /** Time of the scan, even if saving ends after a restart. */
    val createdAtMillis: Long,
    val change: BatchChange,
    val source: DocumentSource,
    /** In capture order. */
    val images: List<BatchImage>,
) {
    val importId: String?
        get() = (change as? BatchChange.NewDocument)?.importId
}

/** A batch whose images are ready to be published. */
data class PreparedBatch(
    val batch: ImageBatch,
    val images: List<StoredImage>,
    /** Positions of the unreadable images in the batch, starting at 1. */
    val missingImages: List<Int>,
)

/** A batch that is not forgotten. */
data class StagedBatch(
    val id: BatchId,
    /** Null when its description is damaged: only its images are left. */
    val batch: ImageBatch?,
    /** How many times in a row finishing it stopped the application. */
    val attempts: Int,
)

data class StagingFailure(
    val cause: StorageError,
    /** True when the images are safe on the phone, so that saving can be tried again. */
    val isKept: Boolean,
)
