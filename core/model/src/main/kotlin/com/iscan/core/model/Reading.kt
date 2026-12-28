package com.iscan.core.model

/** Position relative to the image, from 0 to 1. */
data class RelativeBox(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

/** One line read on an image. It never changes, even when the user corrects the text. */
data class TextLine(
    /** Lines of the same block follow each other. Both numbers start at 0 and follow the reading order. */
    val block: Int,
    val line: Int,
    val text: String,
    /** From 0 to 1, or null when the engine gives none. */
    val confidence: Float?,
    val box: RelativeBox,
)

/**
 * Text of each line of [original], as corrected in [corrected].
 *
 * Null once the user has added or removed lines: nothing tells any more which one is where on the image.
 */
fun correctedLines(
    original: String,
    corrected: String?,
): List<String>? {
    val lines = original.split('\n')
    return if (corrected == null) lines else corrected.split('\n').takeIf { it.size == lines.size }
}

/** What the text engine found on one image. */
data class RecognizedText(
    /** In reading order. Empty when the image has no text. */
    val lines: List<TextLine>,
    /** Name and version of the engine, for the exports. */
    val engine: String,
) {
    /** Whole text: one line of the image per line. */
    val text: String
        get() = lines.joinToString("\n") { it.text }
}

/** A QR code or barcode, with its raw content. */
data class DetectedCode(
    /** Such as `QR_CODE` or `EAN_13`. */
    val format: String,
    val content: String,
)
