package com.iscan.core.extraction

/** Position relative to the image, from 0 to 1. */
data class RelativeBox(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    internal val centerY: Float get() = y + height / 2
}
