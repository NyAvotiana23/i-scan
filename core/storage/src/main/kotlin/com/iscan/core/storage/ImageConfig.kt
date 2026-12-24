package com.iscan.core.storage

import com.iscan.core.model.ImageQuality

/** Every value that decides the size and quality of the stored images. */
internal object ImageConfig {
    /** Longest side of an image and JPEG quality once reduced. */
    data class Reduction(
        val maxSidePx: Int,
        val jpegQuality: Int,
    )

    private val LIGHT = Reduction(maxSidePx = 2_000, jpegQuality = 75)
    private val STANDARD = Reduction(maxSidePx = 3_000, jpegQuality = 85)

    const val THUMBNAIL_SIDE_PX = 400
    const val THUMBNAIL_JPEG_QUALITY = 80

    /** For images received in another format than JPEG. */
    const val CONVERSION_JPEG_QUALITY = 90

    /** For JPEG images whose pixels must be turned: close to lossless, since the text is read afterwards. */
    const val ROTATION_JPEG_QUALITY = 95

    /** Above this, an image to turn or convert is decoded smaller to protect the memory (4 bytes per pixel). */
    const val MAX_DECODED_PIXELS = 16_000_000L

    /** A session of 50 pages from a recent sensor fits in this space. */
    const val MIN_FREE_BYTES_FOR_SCAN = 300L * 1024 * 1024

    /** Below this, a failed copy is explained by a full phone. */
    const val MIN_FREE_BYTES_FOR_COPY = 20L * 1024 * 1024

    const val QUARANTINE_DAYS = 7L

    /** Returns null when the image must stay untouched. */
    fun reductionFor(quality: ImageQuality): Reduction? =
        when (quality) {
            ImageQuality.LIGHT -> LIGHT
            ImageQuality.STANDARD -> STANDARD
            ImageQuality.MAXIMUM -> null
        }
}
