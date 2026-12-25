package com.iscan.core.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException

private const val TAG = "ImageProcessor"
private const val JPEG_MIME_TYPE = "image/jpeg"

internal class UnreadableImageException : IOException("Not an image that this phone can read")

/** The file does look like an image: memory may be what is missing. */
internal class UndecodableImageException(
    cause: Throwable? = null,
) : IOException("Could not decode an image", cause)

internal inline fun <T> reportingLackOfMemory(block: () -> T): T =
    try {
        block()
    } catch (e: OutOfMemoryError) {
        throw UndecodableImageException(e)
    }

/**
 * Decodes and writes images, one file at a time and two bitmaps at most in memory.
 *
 * Throws [UnreadableImageException] if a file is not an image, [UndecodableImageException] if decoding fails.
 */
internal class ImageProcessor(
    private val decodeFile: (String, BitmapFactory.Options) -> Bitmap? = BitmapFactory::decodeFile,
) {
    /**
     * Returns an upright JPEG without location: [source] itself when nothing has to change, so that its
     * pixels are not compressed again before text recognition, otherwise [target].
     */
    fun normalize(
        source: File,
        target: File,
    ): File {
        val isJpeg = readBounds(source).outMimeType == JPEG_MIME_TYPE
        val exif = ExifInterface(source)
        val isUpright = isJpeg && exif.rotationDegrees == 0 && !exif.isFlipped
        if (isUpright && !exif.hasLocation()) return source
        if (!isUpright || !copyWithoutLocation(source, target)) {
            redraw(source, target, exif, isJpeg)
        }
        return target
    }

    /** Writes a JPEG copy of [source] whose longest side is at most [maxSide] and returns its size. */
    fun writeScaled(
        source: File,
        target: File,
        maxSide: Int,
        quality: Int,
    ): ImageSize {
        val size = sizeOf(source)
        val decoded = decode(source, size.sampleSizeFor(size.fitIn(maxSide)))
        val targetSize = size.fitIn(maxSide)
        val scaled = decoded.scale(targetSize.width, targetSize.height)
        if (scaled !== decoded) decoded.recycle()
        scaled.writeJpeg(target, quality)
        return targetSize
    }

    fun sizeOf(file: File): ImageSize = readBounds(file).let { ImageSize(it.outWidth, it.outHeight) }

    /** Returns false when the metadata are damaged: the image must then be written again without them. */
    private fun copyWithoutLocation(
        source: File,
        target: File,
    ): Boolean {
        source.copyTo(target, overwrite = true)
        return try {
            ExifInterface(target).removeLocation()
            target.sync()
            true
        } catch (e: IOException) {
            Log.w(TAG, "Damaged metadata: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun redraw(
        source: File,
        target: File,
        exif: ExifInterface,
        isJpeg: Boolean,
    ) {
        // Turned, the image takes this memory twice: a very large one loses some resolution. It stays above the
        // size that every category keeps, except the one that keeps everything.
        val size = sizeOf(source)
        val reduced = size.fitInPixels(ImageConfig.MAX_DECODED_PIXELS)
        val decoded =
            (if (reduced == size) null else decodeInBands(source, size, reduced))
                ?: decode(source, size.sampleSizeFor(ImageConfig.MAX_DECODED_PIXELS))
        // EXIF describes a horizontal flip followed by a clockwise rotation.
        val matrix = Matrix()
        if (exif.isFlipped) matrix.postScale(-1f, 1f)
        matrix.postRotate(exif.rotationDegrees.toFloat())
        val area = RectF(0f, 0f, decoded.width.toFloat(), decoded.height.toFloat())
        matrix.mapRect(area)
        matrix.postTranslate(-area.left, -area.top)
        val upright = createBitmap(area.width().toInt(), area.height().toInt())
        Canvas(upright).apply {
            // JPEG has no transparency: without a background, transparent areas would turn black.
            drawColor(Color.WHITE)
            drawBitmap(decoded, matrix, null)
        }
        decoded.recycle()
        val quality = if (isJpeg) ImageConfig.ROTATION_JPEG_QUALITY else ImageConfig.CONVERSION_JPEG_QUALITY
        upright.writeJpeg(target, quality)
    }

    private fun readBounds(file: File): BitmapFactory.Options {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) throw UnreadableImageException()
        return options
    }

    private fun decode(
        file: File,
        sampleSize: Int,
    ): Bitmap =
        decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sampleSize })
            ?: throw UndecodableImageException()
}

/** Writes the bitmap, then frees its memory. */
private fun Bitmap.writeJpeg(
    file: File,
    quality: Int,
) {
    try {
        file.writeAtomically { output ->
            if (!compress(Bitmap.CompressFormat.JPEG, quality, output)) throw IOException("JPEG encoding failed")
        }
    } finally {
        recycle()
    }
}
