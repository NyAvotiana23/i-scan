package com.iscan.core.export

import java.io.Closeable
import java.io.File

/**
 * Spreads the documents over as many ZIP files as needed. A document always goes to a single one.
 *
 * Each lot is published as soon as it is complete, after the [finished] ones of an earlier attempt.
 */
internal class ZipLots(
    private val directory: File,
    private val request: ExportRequest,
    private val summary: ExportSummary,
    finished: List<File>,
    private val publish: (File) -> File,
    private val onImage: () -> Unit,
) : Closeable {
    private val isSplit = request.isSplit(summary)
    private val written = finished.toMutableList()
    private var current: ZipArchive? = null

    suspend fun add(document: ExportDocument) {
        val archive = current ?: startNext()
        archive.add(document, onImage)
        // Published at once: an interruption during the next document must not lose it.
        if (archive.documentCount == request.documentsPerLot) finishCurrent()
    }

    fun finish(): List<File> {
        finishCurrent()
        return written
    }

    override fun close() {
        current?.close()
    }

    private fun startNext(): ZipArchive {
        val lot = written.size + 1
        // More documents than announced still open a second lot, which needs its own name.
        val file = File(directory, request.fileName(lot.takeIf { isSplit || lot > 1 }))
        written += file
        return ZipArchive(file, request, summary.maxFaces).also { current = it }
    }

    private fun finishCurrent() {
        val archive = current ?: return
        archive.finish()
        current = null
        written[written.lastIndex] = publish(written.last())
    }
}
