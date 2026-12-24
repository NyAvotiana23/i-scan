package com.iscan.core.export

import com.iscan.core.model.ExportContent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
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
     *
     * Only one export may run at a time in a directory: each one starts by deleting what a killed process
     * left there. Keep the same [ExportRequest.exportedAt] when retrying, for example by storing it in the
     * WorkManager input: file names depend on it, so a retry replaces its own files instead of adding others.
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
                val work = File(outputDirectory, request.baseName + PARTIAL_SUFFIX)
                try {
                    deletePartialExports()
                    if (!work.mkdirs()) throw IOException("Cannot create the export folder")
                    var isEmpty = true
                    val counted = documents.onEach { isEmpty = false }
                    val files = write(work, request, counted, ExportSteps(summary, onProgress))
                    check(!isEmpty) { "There is no document to export" }
                    files.forEach { file ->
                        currentCoroutineContext().ensureActive()
                        published += publish(file)
                    }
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

    private fun deletePartialExports() {
        outputDirectory
            .listFiles { file -> file.name.endsWith(PARTIAL_SUFFIX) }
            .orEmpty()
            .forEach { it.deleteRecursively() }
    }

    private companion object {
        const val PARTIAL_SUFFIX = ".part"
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
