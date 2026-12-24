package com.iscan.core.export

import java.io.Closeable
import java.io.File

/** Spreads the documents over as many ZIP files as needed. A document always goes to a single one. */
internal class ZipLots(
    private val directory: File,
    private val request: ExportRequest,
    private val summary: ExportSummary,
    private val onImage: () -> Unit,
) : Closeable {
    private val isSplit = lotCount(summary.documentCount, request.documentsPerLot) > 1
    private val written = mutableListOf<File>()
    private var current: ZipArchive? = null

    suspend fun add(document: ExportDocument) {
        val open = current?.takeUnless { it.documentCount == request.documentsPerLot }
        val archive = open ?: startNext()
        archive.add(document, onImage)
    }

    fun finish(): List<File> {
        finishCurrent()
        return written
    }

    override fun close() {
        current?.close()
    }

    private fun startNext(): ZipArchive {
        finishCurrent()
        val lot = written.size + 1
        // More documents than announced still open a second lot, which needs its own name.
        val file = File(directory, request.fileName(lot.takeIf { isSplit || lot > 1 }))
        written += file
        return ZipArchive(file, request, summary.maxFaces).also { current = it }
    }

    private fun finishCurrent() {
        current?.finish()
        current = null
    }
}
