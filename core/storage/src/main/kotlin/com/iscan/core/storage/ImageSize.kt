package com.iscan.core.storage

import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class ImageSize(
    val width: Int,
    val height: Int,
) {
    private val longestSide = max(width, height)

    /** Same proportions, with a longest side of at most [maxSide]. */
    fun fitIn(maxSide: Int): ImageSize {
        if (longestSide <= maxSide) return this
        val ratio = maxSide.toDouble() / longestSide
        return ImageSize(
            width = (width * ratio).roundToInt().coerceAtLeast(1),
            height = (height * ratio).roundToInt().coerceAtLeast(1),
        )
    }

    /** Largest power of two that still decodes at least [target], so that the final scaling stays sharp. */
    fun sampleSizeFor(target: ImageSize): Int {
        var sample = 1
        while (width / (sample * 2) >= target.width && height / (sample * 2) >= target.height) sample *= 2
        return sample
    }

    /** Same proportions, with at most [maxPixels]. */
    fun fitInPixels(maxPixels: Long): ImageSize {
        val pixels = width.toLong() * height
        if (pixels <= maxPixels) return this
        val ratio = sqrt(maxPixels.toDouble() / pixels)
        return ImageSize((width * ratio).toInt().coerceAtLeast(1), (height * ratio).toInt().coerceAtLeast(1))
    }

    /** Smallest power of two that decodes at most [maxPixels]. */
    fun sampleSizeFor(maxPixels: Long): Int {
        var sample = 1
        while ((width / sample).toLong() * (height / sample) > maxPixels) sample *= 2
        return sample
    }
}
