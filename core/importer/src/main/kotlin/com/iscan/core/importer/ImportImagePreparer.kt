package com.iscan.core.importer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StepListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/** Turns the pages of PDF files into images that `ImageStore` can copy. It reads the other formats by itself. */
internal class ImportImagePreparer
    @Inject
    constructor() {
        /**
         * Returns one image per page of [document], in order, or the first file that failed.
         *
         * The pages of PDF files are written in [directory], one at a time in memory. Those already there are
         * kept: a long book goes on where it was stopped. [onPageReady] receives the number of them.
         */
        suspend fun prepare(
            plan: ImportPlan,
            document: PlannedDocument,
            directory: File,
            pdfs: PdfSession,
            onPageReady: StepListener = { _, _ -> },
        ): Outcome<List<ImageUri>, FailedFile> =
            withContext(Dispatchers.IO) {
                var pdfPages = 0
                val images = mutableListOf<ImageUri>()
                for (page in document.pages) {
                    ensureActive()
                    val file = plan.files[page.file]
                    if (file.format != ImportFormat.PDF) {
                        images += file.uri
                        continue
                    }
                    val target = File(directory, "${images.size}.jpg")
                    val isNew = !target.exists()
                    val result = importing { if (isNew) pdfs.writePage(file.uri, page.page, target) }
                    if (result is Outcome.Failure) {
                        return@withContext Outcome.Failure(FailedFile(file.uri, file.name, result.error))
                    }
                    images += ImageUri(target.toUri().toString())
                    onPageReady(++pdfPages, isNew)
                }
                Outcome.Success(images)
            }

        private fun PdfSession.writePage(
            uri: ImageUri,
            page: Int,
            target: File,
        ) = open(uri).renderPage(page, ImportConfig.PDF_PAGE_LONG_SIDE_PX).writeJpegAndRecycle(target)
    }

internal fun PdfRenderer.renderPage(
    index: Int,
    longSidePx: Int,
): Bitmap =
    try {
        openPage(index).use { page ->
            val scale = longSidePx.toDouble() / max(page.width, page.height)
            val bitmap =
                createBitmap(
                    (page.width * scale).roundToInt().coerceAtLeast(1),
                    (page.height * scale).roundToInt().coerceAtLeast(1),
                )
            // A PDF page has no background of its own.
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        }
    } catch (e: IllegalStateException) {
        // The file opens, but this page is damaged.
        throw ImportException(ImportError.PDF_DAMAGED, e)
    }

/** Writes the whole file or nothing, so that a page found after an interruption is complete. */
private fun Bitmap.writeJpegAndRecycle(target: File) {
    val temporary = File("${target.path}.tmp")
    val isWritten =
        try {
            target.parentFile?.mkdirs()
            FileOutputStream(temporary).use { output ->
                val isEncoded = compress(Bitmap.CompressFormat.JPEG, ImportConfig.PDF_PAGE_JPEG_QUALITY, output)
                output.fd.sync()
                isEncoded
            }
        } catch (e: IOException) {
            throw writeFailure(target.absoluteFile.parentFile ?: target, e, otherwise = ImportError.WRITE_FAILED)
        } finally {
            // Pixels are outside the Java heap: waiting for the garbage collector could fill the memory.
            recycle()
        }
    if (!isWritten || !temporary.renameTo(target)) throw ImportException(ImportError.WRITE_FAILED)
}
