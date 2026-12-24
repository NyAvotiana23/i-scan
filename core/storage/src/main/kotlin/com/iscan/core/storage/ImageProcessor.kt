package com.iscan.core.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject

private const val JPEG_MIME_TYPE = "image/jpeg"

/** Decodes and writes images, one file at a time. Throws [UnreadableImageException] if it is not an image. */
internal class ImageProcessor
    @Inject
    constructor() {
        /** Makes [file] an upright JPEG without location and returns its size. */
        fun normalize(file: File): ImageSize {
            val isJpeg = readBounds(file).outMimeType == JPEG_MIME_TYPE
            val exif = ExifInterface(file)
            return if (isJpeg && exif.rotationDegrees == 0 && !exif.isFlipped) {
                // The pixels stay untouched: no new compression before text recognition.
                exif.removeLocation()
                sizeOf(file)
            } else {
                redraw(
                    file,
                    exif,
                    if (isJpeg) ImageConfig.ROTATION_JPEG_QUALITY else ImageConfig.CONVERSION_JPEG_QUALITY,
                )
            }
        }

        /** Writes a JPEG copy of [source] whose longest side is at most [maxSide] and returns its size. */
        fun writeScaled(
            source: File,
            target: File,
            maxSide: Int,
            quality: Int,
        ): ImageSize {
            val size = sizeOf(source)
            val targetSize = size.fitIn(maxSide)
            decode(source, size.sampleSizeFor(targetSize))
                .scale(targetSize.width, targetSize.height)
                .writeJpeg(target, quality)
            return targetSize
        }

        fun sizeOf(file: File): ImageSize = readBounds(file).let { ImageSize(it.outWidth, it.outHeight) }

        private fun redraw(
            file: File,
            exif: ExifInterface,
            quality: Int,
        ): ImageSize {
            val decoded = decode(file, sizeOf(file).sampleSizeFor(ImageConfig.MAX_DECODED_PIXELS))
            // EXIF describes a horizontal flip followed by a clockwise rotation.
            val matrix = Matrix()
            if (exif.isFlipped) matrix.postScale(-1f, 1f)
            matrix.postRotate(exif.rotationDegrees.toFloat())
            val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            // JPEG has no transparency: without a background, transparent areas would turn black.
            val opaque = createBitmap(upright.width, upright.height)
            Canvas(opaque).apply {
                drawColor(Color.WHITE)
                drawBitmap(upright, 0f, 0f, null)
            }
            opaque.writeJpeg(file, quality)
            return ImageSize(opaque.width, opaque.height)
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
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sampleSize })
                ?: throw UnreadableImageException()
    }

private fun Bitmap.writeJpeg(
    file: File,
    quality: Int,
) {
    FileOutputStream(file).use { output ->
        if (!compress(Bitmap.CompressFormat.JPEG, quality, output)) throw IOException("JPEG encoding failed")
        output.fd.sync()
    }
}
