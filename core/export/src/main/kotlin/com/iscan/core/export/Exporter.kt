package com.iscan.core.export

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Writes exports to [outputDirectory], reading the documents one at a time. */
class Exporter(
    private val outputDirectory: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Returns the files written: one, or one per lot. After a failure or a cancellation, none is left.
     *
     * [documents] is collected once. [onProgress] is called on the export thread after each image.
     */
    suspend fun export(
        request: ExportRequest,
        summary: ExportSummary,
        documents: Flow<ExportDocument>,
        onProgress: (ExportProgress) -> Unit = {},
    ): List<File> {
        val published = mutableListOf<File>()
        var isComplete = false
        try {
            withContext(dispatcher) {
                // Everything is prepared apart: a killed process never leaves a file that looks complete.
                val work = File(outputDirectory, "${request.baseName}.part")
                try {
                    work.recreate()
                    val files = write(work, request, documents, ExportSteps(summary, onProgress))
                    currentCoroutineContext().ensureActive()
                    files.forEach { published += publish(it) }
                } finally {
                    work.deleteRecursively()
                }
            }
            isComplete = true
            return published
        } finally {
            if (!isComplete) published.forEach { it.delete() }
        }
    }

    private suspend fun write(
        work: File,
        request: ExportRequest,
        documents: Flow<ExportDocument>,
        steps: ExportSteps,
    ): List<File> =
            when (request.content) {
                ExportContent.CSV -> {
                    val report = CsvReport(request, steps.summary.maxFaces)
                    writeText(File(work, request.fileName(null)), report.header(), documents, steps, report::rows)
                }

                ExportContent.TXT -> {
                    val report = TxtReport(request.customFields)
                    writeText(File(work, request.fileName(null)), "", documents, steps, report::section)
                }

                ExportContent.FULL_ZIP, ExportContent.ZIP_WITHOUT_IMAGES -> {
                    ZipLots(work, request, steps.summary, steps::imageDone).use { lots ->
                        documents.collect { lots.add(it) }
                        lots.finish()
                    }
                }
            }

    private suspend fun writeText(
        file: File,
        header: String,
        documents: Flow<ExportDocument>,
        steps: ExportSteps,
        section: (ExportDocument) -> String,
    ): List<File> {
        file.bufferedWriter().use { writer ->
            writer.write(header)
            documents.collect { document ->
                currentCoroutineContext().ensureActive()
                writer.write(section(document))
                repeat(document.parts.sumOf { it.images.size }) { steps.imageDone() }
            }
        }
        return listOf(file)
    }

    private fun publish(file: File): File {
        val target = File(outputDirectory, file.name)
        // Retrying the same export after the process was killed may find its own file.
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return target
    }

    private fun File.recreate() {
        deleteRecursively()
        if (!mkdirs()) throw IOException("Cannot create the export folder")
    }
}

private class ExportSteps(
    val summary: ExportSummary,
    private val onProgress: (ExportProgress) -> Unit,
) {
    private var imagesDone = 0

    fun imageDone() {
        imagesDone++
        onProgress(ExportProgress(imagesDone, summary.imageCount))
    }
}
