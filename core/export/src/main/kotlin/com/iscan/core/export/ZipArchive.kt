package com.iscan.core.export

import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ExportContent
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val COPY_BUFFER_BYTES = 64 * 1024

/**
 * One ZIP of the export.
 *
 * A ZIP is written one entry at a time, but each document adds to the images and to the three reports.
 * The reports therefore grow in files next to the ZIP and enter it in [finish], so that the documents
 * are read once and never kept in memory.
 */
internal class ZipArchive(
    file: File,
    private val request: ExportRequest,
    maxFaces: Int,
) : Closeable {
    private val csv = CsvReport(request, maxFaces)
    private val txt = TxtReport(request.customFields)
    private val metadata = MetadataReport(request.customFields)
    private val withImages = request.content == ExportContent.FULL_ZIP

    private val csvFile = File(file.path + ".csv")
    private val txtFile = File(file.path + ".txt")
    private val indexFile = File(file.path + ".json")
    private val output = file.outputStream()
    private val zip = ZipOutputStream(output.buffered())
    private val csvWriter = csvFile.bufferedWriter()
    private val txtWriter = txtFile.bufferedWriter()
    private val indexWriter = indexFile.bufferedWriter()
    private val categories = linkedSetOf<CategorySettings>()

    var documentCount = 0
        private set

    init {
        csvWriter.write(csv.header())
    }

    suspend fun add(
        document: ExportDocument,
        onImage: () -> Unit,
    ) {
        document.rows().forEach { row ->
            row.parts.forEach { part ->
                part.images.forEach { image ->
                    addImage(row, part, image)
                    onImage()
                }
            }
        }
        csvWriter.write(csv.rows(document))
        txtWriter.write(txt.section(document))
        indexWriter.write(if (documentCount == 0) "\n" else ",\n")
        indexWriter.write(indexEntry(document, withImages).toString())
        categories += document.category
        documentCount++
    }

    fun finish() {
        listOf(csvWriter, txtWriter, indexWriter).forEach { it.close() }
        addText("prompt-recherche.txt", request.prompt)
        addFile("resultats.csv", csvFile)
        addFile("resultats.txt", txtFile)
        addIndex()
        closeZip()
        listOf(csvFile, txtFile, indexFile).forEach { it.delete() }
    }

    override fun close() {
        csvWriter.use { txtWriter.use { indexWriter.use { closeZip() } } }
    }

    /** When the disk is full, closing the ZIP fails before it reaches the file, which must still be closed. */
    private fun closeZip() {
        output.use { zip.close() }
    }

    private suspend fun addImage(
        row: ExportRow,
        part: ExportPart,
        image: ExportImage,
    ) {
        currentCoroutineContext().ensureActive()
        val folder = row.document.imagePath(part, image)
        if (withImages) {
            // Compressing a JPEG again costs time and saves nothing.
            zip.setLevel(Deflater.NO_COMPRESSION)
            zip.putNextEntry(ZipEntry("$folder/${image.fileName}"))
            image.open().use { copyToZip(it) }
            zip.closeEntry()
            zip.setLevel(Deflater.DEFAULT_COMPRESSION)
        }
        addText("$folder/$METADATA_FILE", metadata.of(row, part, image))
    }

    private suspend fun copyToZip(input: InputStream) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var read = input.read(buffer)
        while (read >= 0) {
            currentCoroutineContext().ensureActive()
            zip.write(buffer, 0, read)
            read = input.read(buffer)
        }
    }

    private fun addText(
        path: String,
        text: String,
    ) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(text.toByteArray())
        zip.closeEntry()
    }

    private fun addFile(
        path: String,
        file: File,
    ) {
        zip.putNextEntry(ZipEntry(path))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    /** Puts the documents, already written as JSON, at the end of the header object. */
    private fun addIndex() {
        val header = indexHeader(request, categories).toString().removeSuffix("}")
        zip.putNextEntry(ZipEntry("index.json"))
        zip.write("$header,\"documents\":[".toByteArray())
        indexFile.inputStream().use { it.copyTo(zip) }
        zip.write("\n]}\n".toByteArray())
        zip.closeEntry()
    }
}
