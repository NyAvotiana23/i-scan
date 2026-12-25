package com.iscan.core.backup

import java.io.FilterOutputStream
import java.io.OutputStream

private const val STEPS = 100

/** Lets a progress through only when the user could see the difference. */
internal class ProgressFilter(
    private val show: (Float) -> Unit,
) {
    private var last = -1

    fun report(progress: Float) {
        val step = (progress * STEPS).toInt()
        if (step != last) show(progress.coerceIn(0f, 1f))
        last = step
    }
}

internal class CountingOutput(
    private val output: OutputStream,
) : FilterOutputStream(output) {
    var count = 0L
        private set

    override fun write(byte: Int) {
        output.write(byte)
        count++
    }

    override fun write(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ) {
        output.write(buffer, offset, length)
        count += length
    }
}
