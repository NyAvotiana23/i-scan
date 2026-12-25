package com.iscan.core.storage

import android.content.ContentResolver
import android.util.Log
import androidx.core.net.toUri
import com.iscan.core.model.BatchImage
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.StepListener
import com.iscan.core.model.StoredImage
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

private const val TAG = "BatchPreparer"

/** Turns the images received into images ready to be published. */
internal class BatchPreparer(
    private val resolver: ContentResolver,
    private val folders: ImageFolders,
    private val processor: ImageProcessor,
) {
    /** Copies every image before working on the first one, since their addresses do not last. */
    suspend fun prepare(
        batch: ImageBatch,
        onStep: StepListener,
    ): PreparedBatch {
        val folder = BatchFolder(folders, batch.id)
        val saved = folder.describe(batch)
        copyAll(folder, saved.images, onStep)
        val failures = mutableListOf<IOException>()
        val stored =
            saved.images.mapIndexed { index, image ->
                val isNew = !finished(folder, image.name).exists()
                val result =
                    try {
                        store(folder, image.name)
                    } catch (e: UndecodableImageException) {
                        failures += e
                        null
                    }
                onStep(saved.images.size + index + 1, isNew && result != null)
                result
            }
        // The others are ready: the next try only has these images left.
        failures.firstOrNull()?.let { throw it }
        return PreparedBatch(
            batch = saved,
            images = stored.filterNotNull(),
            missingImages = stored.indices.filter { stored[it] == null }.map { it + 1 },
        )
    }

    /** Copies as many images as possible, then reports the first failure that is worth another try. */
    private suspend fun copyAll(
        folder: BatchFolder,
        images: List<BatchImage>,
        onStep: StepListener,
    ) {
        val failures =
            images.mapIndexedNotNull { index, image ->
                val isNew = !finished(folder, image.name).exists() && !folder.raw(image.name).exists()
                val failure = if (isNew) copy(image, folder.raw(image.name)) else null
                onStep(index + 1, isNew && failure == null)
                failure
            }
        folder.folder.sync()
        failures.firstOrNull()?.let { throw it }
    }

    private fun copy(
        image: BatchImage,
        target: File,
    ): IOException? =
        runCatching { open(image)?.use { input -> target.writeAtomically { input.copyTo(it) } } }
            .exceptionOrNull()
            ?.let { it as? IOException ?: unreadable(it) }

    /** Returns null when the image no longer exists or can no longer be read. */
    private fun open(image: BatchImage): InputStream? =
        runCatching { resolver.openInputStream(image.uri.toUri()) }
            .getOrElse { if (it is IOException && it !is FileNotFoundException) throw it else unreadable(it) }

    /**
     * Returns null when the image is unreadable.
     *
     * A failed decoding may come from a lack of memory: it is only final the second time.
     */
    private fun store(
        folder: BatchFolder,
        name: String,
    ): StoredImage? =
        try {
            reportingLackOfMemory {
                val file = finished(folder, name)
                if (!file.exists()) {
                    makeReady(folder, name)
                } else if (!folder.thumbnail(name).exists() && !File(folders.thumbnails, name).exists()) {
                    makeThumbnail(folder, name, file)
                }
                val size = processor.sizeOf(finished(folder, name))
                StoredImage(name, size.width, size.height)
            }
        } catch (e: UnreadableImageException) {
            unreadable(e)
        } catch (e: UndecodableImageException) {
            if (!folder.hasFailedBefore(name)) throw e
            unreadable(e)
        }

    private fun makeReady(
        folder: BatchFolder,
        name: String,
    ) {
        val raw = folder.raw(name)
        val upright = processor.normalize(raw, File(folder.folder, "work-$name"))
        makeThumbnail(folder, name, upright)
        upright.moveTo(folder.ready(name))
        folder.folder.sync()
        raw.deleteOrLog()
    }

    private fun makeThumbnail(
        folder: BatchFolder,
        name: String,
        image: File,
    ) = processor.writeScaled(
        source = image,
        target = folder.thumbnail(name),
        maxSide = ImageConfig.THUMBNAIL_SIDE_PX,
        quality = ImageConfig.THUMBNAIL_JPEG_QUALITY,
    )

    /** The published image if the batch had gone that far, otherwise the one ready to be. */
    private fun finished(
        folder: BatchFolder,
        name: String,
    ): File = File(folders.images, name).takeIf { it.exists() } ?: folder.ready(name)
}

/**
 * The image belongs to another application, which can send back any exception through Android, such as an
 * expired permission.
 */
private fun unreadable(cause: Throwable): Nothing? {
    if (cause is Error) throw cause
    // Only the kind of failure: its message could contain the address of an image.
    Log.w(TAG, "Image skipped: ${cause.javaClass.simpleName}")
    return null
}
