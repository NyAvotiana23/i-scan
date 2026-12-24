package com.iscan.core.storage

import android.content.Context
import android.util.Log
import com.iscan.core.model.BatchId
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.StagingFailure
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "ImageStore"

/** Opens the private image files. A single instance must exist: it holds their lock. */
fun openImageStore(context: Context): ImageStore = FileImageStore(context)

internal class FileImageStore(
    context: Context,
) : ImageStore {
    private val folders = ImageFolders(context)
    private val processor = ImageProcessor()
    private val preparer = BatchPreparer(context.contentResolver, folders, processor)

    /** An image being reduced must neither be deleted nor come back once deleted. */
    private val published = Mutex()

    override suspend fun prepare(batch: ImageBatch): Outcome<PreparedBatch, StagingFailure> =
        withContext(Dispatchers.IO) {
            val result =
                folders.attempt {
                    folders.create()
                    preparer.prepare(batch)
                }
            when (result) {
                is Outcome.Success -> {
                    result
                }

                is Outcome.Failure -> {
                    Outcome.Failure(StagingFailure(result.error, BatchFolder(folders, batch.id).hasManifest()))
                }
            }
        }

    override suspend fun publish(prepared: PreparedBatch): Boolean =
        withContext(Dispatchers.IO) {
            val folder = BatchFolder(folders, prepared.batch.id)
            val result =
                folders.attempt {
                    prepared.images.filterNot { imageFile(it.name).exists() }.forEach {
                        // The image comes last: when it is in place, its thumbnail is too.
                        folder.thumbnail(it.name).moveTo(thumbnailFile(it.name))
                        folder.ready(it.name).moveTo(imageFile(it.name))
                    }
                    folders.thumbnails.sync()
                    folders.images.sync()
                }
            result is Outcome.Success
        }

    override suspend fun forget(id: BatchId) = withContext(Dispatchers.IO) { BatchFolder(folders, id).delete() }

    override suspend fun pendingBatches(): List<ImageBatch> =
        withContext(Dispatchers.IO) { folders.staging.children().mapNotNull { BatchFolder(it).read() } }

    override suspend fun recordAttempt(id: BatchId): Int =
        withContext(Dispatchers.IO) {
            // A full disk is not an attempt that failed.
            val count = folders.attempt { BatchFolder(folders, id).recordAttempt() }
            if (count is Outcome.Success) count.value else 0
        }

    override suspend fun delete(names: Collection<String>) =
        withContext(Dispatchers.IO) {
            published.withLock {
                names.forEach { name -> listOf(imageFile(name), thumbnailFile(name)).forEach { it.deleteOrLog() } }
            }
        }

    override suspend fun clean(
        referencedNames: Set<String>,
        isActive: (BatchId) -> Boolean,
    ) {
        val expected = referencedNames + pendingBatches().flatMap { batch -> batch.images.map { it.name } }
        withContext(Dispatchers.IO) {
            published.withLock {
                val result =
                    folders.attempt {
                        folders.create()
                        folders.clean(expected, isActive)
                    }
                if (result is Outcome.Failure) Log.w(TAG, "Cleaning stopped: ${result.error}")
            }
        }
    }

    override suspend fun reduce(
        name: String,
        quality: ImageQuality,
    ): Outcome<StoredImage, StorageError> =
        withContext(Dispatchers.IO) {
            published.withLock {
                folders.attempt {
                    val file = imageFile(name)
                    val reduction = ImageConfig.reductionFor(quality)
                    var size = processor.sizeOf(file)
                    if (reduction != null && size.fitIn(reduction.maxSidePx) != size) {
                        size = processor.writeScaled(file, file, reduction.maxSidePx, reduction.jpegQuality)
                        folders.images.sync()
                    }
                    StoredImage(name, size.width, size.height)
                }
            }
        }

    override fun imageFile(name: String): File = File(folders.images, name)

    override fun thumbnailFile(name: String): File = File(folders.thumbnails, name)
}

/** Runs [block] and turns its failures into a reason that can be shown. */
private inline fun <T> ImageFolders.attempt(block: () -> T): Outcome<T, StorageError> =
    try {
        Outcome.Success(block())
    } catch (e: UnreadableImageException) {
        failure(e, StorageError.UNREADABLE_IMAGE)
    } catch (e: IOException) {
        val isFull = freeBytes() < ImageConfig.MIN_FREE_BYTES_FOR_COPY
        failure(e, if (isFull) StorageError.NOT_ENOUGH_SPACE else StorageError.WRITE_FAILED)
    } catch (e: OutOfMemoryError) {
        failure(e, StorageError.OUT_OF_MEMORY)
    }

private fun failure(
    cause: Throwable,
    error: StorageError,
): Outcome.Failure<StorageError> {
    // Only the kind of failure: its message could contain the address of an image.
    Log.w(TAG, "$error: ${cause.javaClass.simpleName}")
    return Outcome.Failure(error)
}

private fun ImageFolders.clean(
    expectedNames: Set<String>,
    isActive: (BatchId) -> Boolean,
) {
    images.children().filter { it.name !in expectedNames }.forEach { it.isolateIn(quarantine) }
    thumbnails.children().filter { it.name !in expectedNames }.forEach { it.deleteOrLog() }
    staging.children().forEach { folder ->
        val batch = BatchFolder(folder)
        when {
            // A running save has just created it.
            isActive(BatchId(folder.name)) -> Unit

            !batch.hasManifest() -> folder.deleteOrLog()

            // Written by another version of the application: its images may still matter.
            batch.read() == null -> folder.isolateIn(quarantine)
        }
    }
    val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(ImageConfig.QUARANTINE_DAYS)
    quarantine.children().filter { it.lastModified() < limit }.forEach { it.deleteOrLog() }
}

private fun File.isolateIn(quarantine: File) {
    // The delay starts now, not when the image was scanned.
    setLastModified(System.currentTimeMillis())
    moveTo(File(quarantine, name))
}
