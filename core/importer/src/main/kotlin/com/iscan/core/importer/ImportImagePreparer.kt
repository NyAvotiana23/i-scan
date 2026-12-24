package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.pdf.PdfRenderer
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/** Turns the source files of a document into JPEG images that `ImageStore` can copy. */
class ImportImagePreparer
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val resolver = context.contentResolver

        /**
         * Returns one image per page of [document], in order, or the first file that failed.
         *
         * A JPEG is returned as it is, at its original address. Everything else is written in [directory],
         * which the caller deletes once the images are stored, or after a failure. Only one image is in
         * memory at a time. [onImageReady] receives the number of images ready so far.
         */
        suspend fun prepare(
            plan: ImportPlan,
            document: PlannedDocument,
            directory: File,
            onImageReady: suspend (Int) -> Unit = {},
        ): Outcome<List<ImageUri>, FailedFile> =
            withContext(Dispatchers.IO) {
                val images = mutableListOf<ImageUri>()
                PdfSession(context).use { pdfs ->
                    for (page in document.pages) {
                        ensureActive()
                        val file = plan.files[page.file]
                        val target = File(directory, "${images.size}.jpg")
                        when (val result = importing { prepare(file, page.page, target, pdfs) }) {
                            is Outcome.Success -> {
                                images += result.value
                            }

                            is Outcome.Failure -> {
                                return@withContext Outcome.Failure(FailedFile(file.uri, file.name, result.error))
                            }
                        }
                        onImageReady(images.size)
                    }
                }
                Outcome.Success(images)
            }

        private fun prepare(
            file: ImportFile,
            page: Int,
            target: File,
            pdfs: PdfSession,
        ): ImageUri {
            if (file.format == ImportFormat.JPEG) return file.uri
            if (file.format == ImportFormat.PDF) {
                pdfs.open(file.uri).renderPage(page, ImportConfig.PDF_PAGE_LONG_SIDE_PX).writeJpegAndRecycle(target)
            } else {
                decodeOpaque(file.uri).writeJpegAndRecycle(target)
                copyOrientation(file.uri, target)
            }
            return ImageUri(target.toUri().toString())
        }

        private fun decodeOpaque(uri: ImageUri): Bitmap {
            val bounds = resolver.readBounds(uri)
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, ImportConfig.MAX_DECODED_PIXELS)
                    // Lets the background be drawn in place, without a second image in memory.
                    inMutable = true
                }
            val bitmap =
                resolver.openSource(uri).use { BitmapFactory.decodeStream(it, null, options) }
                    ?: throw ImportException(ImportError.UNREADABLE)
            // JPEG has no transparency: transparent areas would turn black.
            if (bitmap.hasAlpha()) bitmap.applyCanvas { drawColor(Color.WHITE, PorterDuff.Mode.DST_OVER) }
            return bitmap
        }

        /** The decoder ignores the orientation: it is passed on to `ImageStore`, which turns the image. */
        private fun copyOrientation(
            uri: ImageUri,
            target: File,
        ) {
            val upright = ExifInterface.ORIENTATION_NORMAL
            val orientation = resolver.readExif(uri).getAttributeInt(ExifInterface.TAG_ORIENTATION, upright)
            if (orientation == upright || orientation == ExifInterface.ORIENTATION_UNDEFINED) return
            ExifInterface(target).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
        }
    }

/** Smallest power of two that decodes at most [maxPixels]. */
internal fun sampleSizeFor(
    width: Int,
    height: Int,
    maxPixels: Long,
): Int {
    var sample = 1
    while ((width / sample).toLong() * (height / sample) > maxPixels) sample *= 2
    return sample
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

private fun Bitmap.writeJpegAndRecycle(target: File) {
    val isWritten =
        try {
            target.parentFile?.mkdirs()
            target.outputStream().use { compress(Bitmap.CompressFormat.JPEG, ImportConfig.JPEG_QUALITY, it) }
        } catch (e: IOException) {
            throw ImportException(ImportError.WRITE_FAILED, e)
        } finally {
            // Pixels are outside the Java heap: waiting for the garbage collector could fill the memory.
            recycle()
        }
    if (!isWritten) throw ImportException(ImportError.WRITE_FAILED)
}
