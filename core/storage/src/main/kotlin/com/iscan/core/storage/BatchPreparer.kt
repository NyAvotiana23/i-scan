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
        val stored = saved.images.map { store(folder, it.name) }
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
        }

    /** Returns null when the image is unreadable. */
    private fun store(
        folder: BatchFolder,
        name: String,
    ): StoredImage? =
        try {
            val file = finished(folder, name)
            if (!file.exists()) makeReady(folder, name)
            val size = processor.sizeOf(file)
            StoredImage(name, size.width, size.height)
        } catch (e: UnreadableImageException) {
            unreadable(e)
        }

    private fun makeReady(
        folder: BatchFolder,
        name: String,
    ) {
        val raw = folder.raw(name)
        val upright = processor.normalize(raw, File(folder.folder, "work-$name"))
        processor.writeScaled(
            source = upright,
            target = folder.thumbnail(name),
            maxSide = ImageConfig.THUMBNAIL_SIDE_PX,
            quality = ImageConfig.THUMBNAIL_JPEG_QUALITY,
        )
        upright.moveTo(folder.ready(name))
        folder.folder.sync()
        raw.deleteOrLog()
    }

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
