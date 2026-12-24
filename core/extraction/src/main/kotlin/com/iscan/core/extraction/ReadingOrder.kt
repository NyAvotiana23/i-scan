package com.iscan.core.extraction

import com.iscan.core.model.RelativeBox
import kotlin.math.abs
import kotlin.math.min

/** Two blocks share a line when their centers are closer than this part of the smaller height. */
private const val LINE_TOLERANCE = 0.5f

/** Sorts blocks from top to bottom, then from left to right among blocks of the same line. */
fun <T> sortForReading(
    items: List<T>,
    boxOf: (T) -> RelativeBox,
): List<T> {
    val lines = mutableListOf<MutableList<T>>()
    items.sortedWith(compareBy({ boxOf(it).y }, { boxOf(it).x })).forEach { item ->
        // Compared with the first block only: on a tilted photo, each block could otherwise pull in the next line.
        val line = lines.firstOrNull { isSameLine(boxOf(it.first()), boxOf(item)) }
        if (line == null) lines += mutableListOf(item) else line += item
    }
    return lines.flatMap { line -> line.sortedBy { boxOf(it).x } }
}

private fun isSameLine(
    first: RelativeBox,
    second: RelativeBox,
): Boolean = abs(first.centerY - second.centerY) < LINE_TOLERANCE * min(first.height, second.height)

private val RelativeBox.centerY: Float get() = y + height / 2
