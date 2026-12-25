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

/** Lots written by an earlier attempt at the same export, and the images they hold. */
data class FinishedLots(
    val files: List<File> = emptyList(),
    val imageCount: Int = 0,
)

/** Writes an export to [outputDirectory], reading the documents one at a time. */
class Exporter(
    private val outputDirectory: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Returns the files written: one, or one per lot.
     *
     * [documents] is collected once, and starts after the documents of [finished]. [onProgress] is called on the
     * export thread after each image.
     *
     * A lot appears in the directory once it is complete, and stays there if the export stops later: another attempt
     * goes on after it. Keep the same [ExportRequest.exportedAt] when retrying, for file names depend on it.
     */
    suspend fun export(
        request: ExportRequest,
        summary: ExportSummary,
        documents: Flow<ExportDocument>,
        finished: FinishedLots = FinishedLots(),
        onProgress: (ExportProgress) -> Unit = {},
    ): List<File> =
        withContext(dispatcher) {
            // Everything is prepared apart: a killed process never leaves a file that looks complete.
            val work = File(outputDirectory, request.baseName + PARTIAL_SUFFIX)
            try {
                // A killed process may have left it.
                work.deleteRecursively()
                if (!work.mkdirs()) throw IOException("Cannot create the export folder")
                var isEmpty = finished.files.isEmpty()
                val counted = documents.onEach { isEmpty = false }
                val steps = ExportSteps(summary, finished.imageCount, onProgress)
                val files =
                    if (request.content.isZip) {
                        writeLots(work, request, counted, finished, steps)
                    } else {
                        listOf(writeText(work, request, counted, steps))
                    }
                check(!isEmpty) { "There is no document to export" }
                currentCoroutineContext().ensureActive()
                files.map { if (it.parentFile == work) publish(it) else it }
            } finally {
                work.deleteRecursively()
            }
        }

    private suspend fun writeLots(
        work: File,
        request: ExportRequest,
        documents: Flow<ExportDocument>,
        finished: FinishedLots,
        steps: ExportSteps,
    ): List<File> =
        ZipLots(work, request, steps.summary, finished.files, ::publish, steps::imageDone).use { lots ->
            documents.collect { lots.add(it) }
            lots.finish()
        }

    private suspend fun writeText(
        work: File,
        request: ExportRequest,
        documents: Flow<ExportDocument>,
        steps: ExportSteps,
    ): File {
        val file = File(work, request.fileName(null))
        if (request.content == ExportContent.CSV) {
            val report = CsvReport(request, steps.summary.maxFaces)
            writeText(file, report.header(), documents, steps, report::rows)
        } else {
            writeText(file, "", documents, steps, TxtReport(request.customFields)::section)
        }
        return file
    }

    private suspend fun writeText(
        file: File,
        header: String,
        documents: Flow<ExportDocument>,
        steps: ExportSteps,
        section: (ExportDocument) -> String,
    ) {
        file.bufferedWriter().use { writer ->
            writer.write(header)
            documents.collect { document ->
                currentCoroutineContext().ensureActive()
                writer.write(section(document))
                repeat(document.parts.sumOf { it.images.size }) { steps.imageDone() }
            }
        }
    }

    private fun publish(file: File): File {
        val target = File(outputDirectory, file.name)
        // Retrying the same export after the process was killed may find its own file.
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return target
    }

    private companion object {
        const val PARTIAL_SUFFIX = ".part"
    }
}

private class ExportSteps(
    val summary: ExportSummary,
    private var imagesDone: Int,
    private val onProgress: (ExportProgress) -> Unit,
) {
    fun imageDone() {
        imagesDone++
        onProgress(ExportProgress(imagesDone, summary.imageCount))
    }
}
