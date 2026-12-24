package com.iscan.core.storage

import android.content.ContentResolver
import android.util.Log
import androidx.core.net.toUri
import com.iscan.core.model.BatchImage
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.PreparedBatch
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
    fun prepare(batch: ImageBatch): PreparedBatch {
        val folder = BatchFolder(folders, batch.id)
        val saved = folder.describe(batch)
        copyAll(folder, saved.images)
        val failures = mutableListOf<IOException>()
        val stored =
            saved.images.map { image ->
                try {
                    store(folder, image.name)
                } catch (e: UndecodableImageException) {
                    failures += e
                    null
                }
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
    private fun copyAll(
        folder: BatchFolder,
        images: List<BatchImage>,
    ) {
        val failures =
            images
                .filterNot { finished(folder, it.name).exists() || folder.raw(it.name).exists() }
                .mapNotNull { copy(it, folder.raw(it.name)) }
        folder.folder.sync()
        failures.firstOrNull()?.let { throw it }
    }

    private fun copy(
        image: BatchImage,
        target: File,
    ): IOException? =
        try {
            open(image)?.use { input -> target.writeAtomically { input.copyTo(it) } }
            null
        } catch (e: IOException) {
            e
        }

    /** Returns null when the image no longer exists or can no longer be read. */
    private fun open(image: BatchImage): InputStream? =
        try {
            resolver.openInputStream(image.uri.toUri())
        } catch (e: FileNotFoundException) {
            unreadable(e)
        } catch (e: SecurityException) {
            // The temporary permission has expired.
            unreadable(e)
        } catch (e: IllegalArgumentException) {
            // The application that owns the image can send back any of these three through Android.
            unreadable(e)
        } catch (e: IllegalStateException) {
            unreadable(e)
        } catch (e: UnsupportedOperationException) {
            unreadable(e)
        }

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

// Only the kind of failure: its message could contain the address of an image.
private fun unreadable(cause: Exception): Nothing? {
    Log.w(TAG, "Image skipped: ${cause.javaClass.simpleName}")
    return null
}
