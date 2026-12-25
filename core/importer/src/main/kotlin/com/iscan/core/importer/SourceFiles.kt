package com.iscan.core.importer

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import com.iscan.core.model.ImageUri
import java.io.File
import java.io.IOException
import java.io.InputStream

internal fun ContentResolver.openSource(uri: ImageUri): InputStream =
    openInputStream(uri.value.toUri()) ?: throw ImportException(ImportError.UNREADABLE)

internal fun ContentResolver.readExif(uri: ImageUri): ExifInterface = openSource(uri).use { ExifInterface(it) }

/** Reads the size of an image without decoding it. */
internal fun ContentResolver.readBounds(uri: ImageUri): BitmapFactory.Options {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openSource(uri).use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0) throw ImportException(ImportError.UNREADABLE)
    return options
}

/** Opens a PDF, or explains why it cannot be. The caller closes it. */
internal fun Context.openPdf(uri: ImageUri): PdfRenderer {
    val descriptor = openSeekable(uri)
    return try {
        PdfRenderer(descriptor)
    } catch (e: SecurityException) {
        descriptor.close()
        throw ImportException(ImportError.PDF_PROTECTED, e)
    } catch (e: IOException) {
        descriptor.close()
        throw ImportException(ImportError.PDF_DAMAGED, e)
    }
}

/** `PdfRenderer` moves inside the file, but cloud applications may only give a stream. */
private fun Context.openSeekable(uri: ImageUri): ParcelFileDescriptor {
    val descriptor =
        contentResolver.openFileDescriptor(uri.value.toUri(), "r") ?: throw ImportException(ImportError.UNREADABLE)
    // Android gives no size for what is not a real file, such as a pipe.
    if (descriptor.statSize >= 0) return descriptor
    descriptor.close()
    val copy = File.createTempFile("import", ".pdf", cacheDir)
    return try {
        contentResolver.openSource(uri).use { input -> copy.outputStream().use { input.copyTo(it) } }
        ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY)
    } catch (e: IOException) {
        // Checked before the copy is deleted: it gives its space back.
        throw writeFailure(cacheDir, e, otherwise = ImportError.UNREADABLE)
    } finally {
        // An open file stays readable once deleted, so nothing is left behind if the application stops.
        copy.delete()
    }
}

/** Keeps PDF files open between two pages: a cloud application may send the whole file again each time. */
internal class PdfSession(
    private val context: Context,
) : AutoCloseable {
    private val renderers = mutableMapOf<ImageUri, PdfRenderer>()

    fun open(uri: ImageUri): PdfRenderer = renderers.getOrPut(uri) { context.openPdf(uri) }

    /** Closes the files that are no longer needed. */
    fun keepOnly(isNeeded: (ImageUri) -> Boolean) {
        val unused = renderers.filterKeys { !isNeeded(it) }
        unused.values.forEach { it.close() }
        renderers -= unused.keys
    }

    override fun close() = keepOnly { false }
}
