package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import dagger.hilt.android.qualifiers.ApplicationContext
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
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        /**
         * Returns one image per page of [document], in order, or the first file that failed.
         *
         * The pages of PDF files are written in [directory], one at a time in memory. Those already there are
         * kept: a long book goes on where it was stopped. [onImageReady] receives the number of images ready,
         * and whether the last one is new.
         */
        suspend fun prepare(
            plan: ImportPlan,
            document: PlannedDocument,
            directory: File,
            onImageReady: suspend (count: Int, isNew: Boolean) -> Unit = { _, _ -> },
        ): Outcome<List<ImageUri>, FailedFile> =
            withContext(Dispatchers.IO) {
                val images = mutableListOf<ImageUri>()
                PdfSession(context).use { pdfs ->
                    for (page in document.pages) {
                        ensureActive()
                        val file = plan.files[page.file]
                        val target = File(directory, "${images.size}.jpg")
                        val isNew = file.format == ImportFormat.PDF && !target.exists()
                        val result = importing { if (isNew) pdfs.writePage(file.uri, page.page, target) }
                        if (result is Outcome.Failure) {
                            return@withContext Outcome.Failure(FailedFile(file.uri, file.name, result.error))
                        }
                        images += if (file.format == ImportFormat.PDF) ImageUri(target.toUri().toString()) else file.uri
                        onImageReady(images.size, isNew)
                    }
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
            throw ImportException(ImportError.WRITE_FAILED, e)
        } finally {
            // Pixels are outside the Java heap: waiting for the garbage collector could fill the memory.
            recycle()
        }
    if (!isWritten || !temporary.renameTo(target)) throw ImportException(ImportError.WRITE_FAILED)
}
