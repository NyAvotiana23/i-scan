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
}

/** An image in private storage, known by a technical name that never changes. */
data class StoredImage(
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
)

/** Space used and left on the phone. */
interface StorageMonitor {
    /** Tells whether enough space is left to start a scan safely. */
    suspend fun hasSpaceForScan(): Boolean

    /** Returns the space taken by images and thumbnails, in bytes. */
    suspend fun usedBytes(): Long

    /** Returns the space left for the application, in bytes. */
    suspend fun freeBytes(): Long
}

/** Image files, used by the repositories. The interface reads files through [ScanImage]. */
interface ImageStore {
    /** Copies images, upright and without location, to a temporary folder; keeps none if one fails. */
    suspend fun stage(images: List<ImageUri>): Outcome<List<StoredImage>, StorageError>

    /** Moves staged images to their final place and tells whether all of them were moved. */
    suspend fun publish(images: List<StoredImage>): Boolean

    /** Deletes images and thumbnails, staged or published. */
    suspend fun delete(names: Collection<String>)

    /** Deletes every file that is not in [referencedNames], temporary files included. */
    suspend fun deleteAllExcept(referencedNames: Set<String>)

    /** Reduces a published image; must only be called once its text has been read. */
    suspend fun reduce(
        name: String,
        quality: ImageQuality,
    ): Outcome<StoredImage, StorageError>

    /** Returns the file of a published image. */
    fun imageFile(name: String): File

    /** Returns the file of a published thumbnail. */
    fun thumbnailFile(name: String): File
}
