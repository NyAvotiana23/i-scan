package com.iscan.core.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.util.Log
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.IOException

private const val TAG = "BandDecoder"
private const val BAND_HEIGHT_PX = 512

/**
 * Decodes [file] at exactly [target], one band at a time: only the result is whole in memory.
 *
 * `BitmapFactory` alone divides the size by two, which would leave a photo of 20 megapixels below the size kept
 * by a category. Returns null when Android cannot read this format in parts.
 */
internal fun decodeInBands(
    file: File,
    size: ImageSize,
    target: ImageSize,
): Bitmap? {
    val decoder =
        try {
            openRegions(file)
        } catch (e: IOException) {
            Log.w(TAG, "Format not read in parts: ${e.javaClass.simpleName}")
            null
        } ?: return null
    val result = createBitmap(target.width, target.height)
    // JPEG has no transparency: without a background, transparent areas would turn black.
    result.eraseColor(Color.WHITE)
    val canvas = Canvas(result)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val options = BitmapFactory.Options().apply { inSampleSize = size.sampleSizeFor(target) }
    val scale = target.height.toFloat() / size.height
    try {
        for (top in 0 until size.height step BAND_HEIGHT_PX) {
            val bottom = minOf(top + BAND_HEIGHT_PX, size.height)
            val band = decoder.decodeRegion(Rect(0, top, size.width, bottom), options)
            canvas.drawBitmap(band, null, RectF(0f, top * scale, target.width.toFloat(), bottom * scale), paint)
            band.recycle()
        }
    } finally {
        decoder.recycle()
    }
    return result
}

private fun openRegions(file: File): BitmapRegionDecoder? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        BitmapRegionDecoder.newInstance(file.path)
    } else {
        @Suppress("DEPRECATION") // The replacement needs Android 12.
        BitmapRegionDecoder.newInstance(file.path, false)
    }
