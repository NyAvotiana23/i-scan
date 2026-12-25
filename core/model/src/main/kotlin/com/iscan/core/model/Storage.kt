package com.iscan.core.model

import java.io.File

/** Address of an image received from another application. It is temporary: copy it at once. */
@JvmInline
value class ImageUri(
    val value: String,
)

/** Why images could not be saved. */
enum class StorageError {
    NOT_ENOUGH_SPACE,

    /** The image is missing, damaged or in an unknown format. */
    UNREADABLE_IMAGE,

    WRITE_FAILED,

    /** The image is too large for the memory left. */
    OUT_OF_MEMORY,

    /** Saving stopped the application several times: it is only tried again on request. */
    INTERRUPTED,

    /** An older scan of the same document, face or page must be saved or given up first. */
    WAITING_FOR_EARLIER,
}

/** An image in private storage, known by a technical name that never changes. */
data class StoredImage(
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
)

/** Space taken by the application, in bytes. */
data class StorageUsage(
    /** Images and thumbnails of the documents. */
    val images: Long,
    /** Texts, values and corrections. */
    val database: Long,
    /** Work in progress, last export, backup being checked or restored, images set aside: deleted by itself. */
    val temporary: Long,
)

/** Space used and left on the phone. */
interface StorageMonitor {
    /** Tells whether enough space is left to start a scan safely. */
    suspend fun hasSpaceForScan(): Boolean

    suspend fun usage(): StorageUsage

    /** Returns the space left for the application, in bytes. */
    suspend fun freeBytes(): Long
}

/** Where the images of the documents are. */
interface ImageFiles {
    /** Returns the file of a published image. */
    fun imageFile(name: String): File

    /** Returns the file of a published thumbnail. */
    fun thumbnailFile(name: String): File
}

/** Receives the number of steps done, and whether the last one is new: after an interruption, some already exist. */
typealias StepListener = suspend (done: Int, isNew: Boolean) -> Unit

/** Image files, used by the repositories. The interface reads files through [ScanImage]. */
interface ImageStore : ImageFiles {
    /**
     * Copies every image, then makes them upright and without location.
     *
     * The batch is described on disk first: a second call finishes what an interruption left. Each image takes
     * two steps: its copy, then its conversion.
     */
    suspend fun prepare(
        batch: ImageBatch,
        onStep: StepListener = { _, _ -> },
    ): Outcome<PreparedBatch, StagingFailure>

    /** Moves prepared images to their final place and tells whether all of them are there. */
    suspend fun publish(prepared: PreparedBatch): Boolean

    /**
     * Deletes the working files of a batch, but not its published images.
     *
     * With [keepImages], the images that were not published are set aside for a few days instead.
     */
    suspend fun forget(
        id: BatchId,
        keepImages: Boolean,
    )

    /** Returns the batches that are not forgotten, oldest first. */
    suspend fun stagedBatches(): List<StagedBatch>

    /** Changes [StagedBatch.attempts]. */
    suspend fun setAttempts(
        id: BatchId,
        count: Int,
    )

    /** Deletes published images and their thumbnails. */
    suspend fun delete(names: Collection<String>)

    /** Sets aside the images that neither [referencedNames] nor a batch mentions, and deletes other leftovers. */
    suspend fun clean(
        referencedNames: Set<String>,
        isActive: (BatchId) -> Boolean,
    )

    /** Keeps the files of the images on the phone during [block], even those of the documents being deleted. */
    suspend fun <T> withoutDeletions(block: suspend () -> T): T

    /** Reduces a published image; must only be called once its text has been read. */
    suspend fun reduce(
        name: String,
        quality: ImageQuality,
    ): Outcome<StoredImage, StorageError>
}
