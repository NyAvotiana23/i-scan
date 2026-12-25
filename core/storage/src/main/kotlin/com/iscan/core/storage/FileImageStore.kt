package com.iscan.core.storage

import android.content.Context
import android.util.Log
import com.iscan.core.model.BatchId
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageFiles
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.StagedBatch
import com.iscan.core.model.StagingFailure
import com.iscan.core.model.StepListener
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val TAG = "ImageStore"

/** Opens the private image files. A single instance must exist: it holds their lock. */
fun openImageStore(context: Context): ImageStore = FileImageStore(context)

internal class FileImageStore(
    context: Context,
    private val processor: ImageProcessor = ImageProcessor(),
    private val folders: ImageFolders = ImageFolders(context),
) : ImageStore,
    ImageFiles by folders {
    private val preparer = BatchPreparer(context.contentResolver, folders, processor)

    /** An image being reduced must neither be deleted nor come back once deleted. */
    private val published = Mutex()

    /** Guarded by [published]. */
    private var keepers = 0
    private val postponed = mutableSetOf<String>()

    override suspend fun prepare(
        batch: ImageBatch,
        onStep: StepListener,
    ): Outcome<PreparedBatch, StagingFailure> =
        withContext(Dispatchers.IO) {
            val result =
                folders.attempt {
                    folders.create()
                    folders.purgeQuarantine()
                    preparer.prepare(batch, onStep)
                }
            when (result) {
                is Outcome.Success -> {
                    result
                }

                is Outcome.Failure -> {
                    Outcome.Failure(StagingFailure(result.error, BatchFolder(folders, batch.id).hasManifest))
                }
            }
        }

    override suspend fun publish(prepared: PreparedBatch): Boolean =
        withContext(Dispatchers.IO) {
            val folder = BatchFolder(folders, prepared.batch.id)
            val result =
                folders.attempt {
                    prepared.images.forEach {
                        folder.thumbnail(it.name).publishTo(thumbnailFile(it.name))
                        folder.ready(it.name).publishTo(imageFile(it.name))
                    }
                    folders.thumbnails.sync()
                    folders.images.sync()
                }
            result is Outcome.Success
        }

    override suspend fun forget(
        id: BatchId,
        keepImages: Boolean,
    ) {
        withContext(Dispatchers.IO) {
            val folder = BatchFolder(folders, id)
            // If an image cannot be set aside, the whole batch stays.
            folders.attempt {
                if (keepImages) folder.unpublished().forEach { folders.isolate(it) }
                folder.delete()
            }
        }
    }

    override suspend fun stagedBatches(): List<StagedBatch> =
        withContext(Dispatchers.IO) {
            folders.staging
                .children()
                .map { BatchFolder(it) }
                .filter { it.hasManifest }
                .map { it.staged() }
                .sortedWith(compareBy({ it.batch?.createdAtMillis ?: Long.MAX_VALUE }, { it.id.value }))
        }

    override suspend fun setAttempts(
        id: BatchId,
        count: Int,
    ) {
        // When the phone is full, attempts are not counted.
        withContext(Dispatchers.IO) { folders.attempt { BatchFolder(folders, id).setAttempts(count) } }
    }

    override suspend fun delete(names: Collection<String>) =
        withContext(Dispatchers.IO) {
            published.withLock { if (keepers > 0) postponed += names else deleteNow(names) }
        }

    private fun deleteNow(names: Collection<String>) =
        names.forEach { name -> listOf(imageFile(name), thumbnailFile(name)).forEach { it.deleteOrLog() } }

    override suspend fun <T> withoutDeletions(block: suspend () -> T): T {
        published.withLock { keepers++ }
        try {
            return block()
        } finally {
            // If the application is closed before, the cleaning at startup finds these files.
            withContext(NonCancellable + Dispatchers.IO) {
                published.withLock {
                    keepers--
                    if (keepers == 0) {
                        deleteNow(postponed)
                        postponed.clear()
                    }
                }
            }
        }
    }

    override suspend fun clean(
        referencedNames: Set<String>,
        isActive: (BatchId) -> Boolean,
    ) {
        val expected = referencedNames + stagedBatches().flatMap { it.batch?.images.orEmpty() }.map { it.name }
        withContext(Dispatchers.IO) {
            published.withLock {
                // A file that no document mentions any more may still be needed. The next start will clean.
                if (keepers > 0) return@withLock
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
}

/** Runs [block] and turns its failures into a reason that can be shown. */
private inline fun <T> ImageFolders.attempt(block: () -> T): Outcome<T, StorageError> =
    try {
        Outcome.Success(block())
    } catch (e: UnreadableImageException) {
        failure(e, StorageError.UNREADABLE_IMAGE)
    } catch (e: UndecodableImageException) {
        failure(e, StorageError.OUT_OF_MEMORY)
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
    // First, so that what is set aside now stays for a while even on a full phone.
    purgeQuarantine()
    images.children().filter { it.name !in expectedNames }.forEach { isolate(it) }
    thumbnails.children().filter { it.name !in expectedNames }.forEach { it.deleteOrLog() }
    // A running save may have just created its folder, before the manifest.
    staging
        .children()
        .filterNot { isActive(BatchId(it.name)) || BatchFolder(it).hasManifest }
        .forEach { it.deleteOrLog() }
}

/** An interruption may have left only one of the two files to move. */
private fun File.publishTo(target: File) {
    if (exists() || !target.exists()) moveTo(target)
}
