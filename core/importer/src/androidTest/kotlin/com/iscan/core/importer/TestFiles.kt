package com.iscan.core.importer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.net.toFile
import androidx.core.net.toUri
import com.iscan.core.model.ImageUri
import java.io.File
import java.util.Base64
import kotlin.math.abs

private const val COLOR_TOLERANCE = 12

/** An empty page that needs the password `secret`: Android cannot write one. */
private val PROTECTED_PDF =
    """
    JVBERi0xLjMKJeLjz9MKMSAwIG9iago8PAovUHJvZHVjZXIgPDQ4ZGRiZGEwNGY+Cj4+CmVuZG9iagoyIDAgb2JqCjw8Ci9UeXBlIC9QYWdlcw
    ovQ291bnQgMQovS2lkcyBbIDQgMCBSIF0KPj4KZW5kb2JqCjMgMCBvYmoKPDwKL1R5cGUgL0NhdGFsb2cKL1BhZ2VzIDIgMCBSCj4+CmVuZG9i
    ago0IDAgb2JqCjw8Ci9UeXBlIC9QYWdlCi9SZXNvdXJjZXMgPDwKPj4KL01lZGlhQm94IFsgMC4wIDAuMCAxMDAgMTAwIF0KL1BhcmVudCAyID
    AgUgo+PgplbmRvYmoKNSAwIG9iago8PAovViAxCi9SIDIKL0xlbmd0aCA0MAovUCA0Mjk0OTY3MjkyCi9GaWx0ZXIgL1N0YW5kYXJkCi9PIDxl
    NWE4ZDI2ODdiZDlkMGNmZjk0NmI3YWM1NWY1MTA4MWRjZjBkMTE2NTU0YzRiZmNiMGE1ZTQ0NmY2OWVhNDhhPgovVSA8MjM3MDk0MjE3OTAxOD
    Y2YTBmODUwOGM2MjZkYjI2ZTg2YTJkMTNmOGFhYzI2M2UzZmQ4Mzk0ZWI3MTQ0Y2QwOD4KPj4KZW5kb2JqCnhyZWYKMCA2CjAwMDAwMDAwMDAg
    NjU1MzUgZiAKMDAwMDAwMDAxNSAwMDAwMCBuIAowMDAwMDAwMDU5IDAwMDAwIG4gCjAwMDAwMDAxMTggMDAwMDAgbiAKMDAwMDAwMDE2NyAwMD
    AwMCBuIAowMDAwMDAwMjYxIDAwMDAwIG4gCnRyYWlsZXIKPDwKL1NpemUgNgovUm9vdCAzIDAgUgovSW5mbyAxIDAgUgovSUQgWyA8MzAzOTM1
    MzMzMTY2NjMzODYxMzczMDMxNjMzNzMwNjIzNzYzMzczMjMzMzAzMDM2MzgzNTM2MzIzNjM4NjQ2Mz4gPDMwMzkzNTMzMzE2NjYzMzg2MTM3Mz
    AzMTYzMzczMDYyMzc2MzM3MzIzMzMwMzAzNjM4MzUzNjMyMzYzODY0NjM+IF0KL0VuY3J5cHQgNSAwIFIKPj4Kc3RhcnR4cmVmCjQ3NQolJUVP
    Rgo=
    """.trimIndent().replace("\n", "")

internal val File.uri: ImageUri
    get() = ImageUri(toUri().toString())

internal val ImageUri.file: File
    get() = value.toUri().toFile()

/** Left half red, right half transparent. */
internal fun File.writeHalfTransparent(
    format: Bitmap.CompressFormat,
    width: Int = 200,
    height: Int = 100,
): File {
    val bitmap = createBitmap(width, height)
    val red = Paint().apply { color = Color.RED }
    bitmap.applyCanvas { drawRect(0f, 0f, width / 2f, height.toFloat(), red) }
    outputStream().use { bitmap.compress(format, 100, it) }
    bitmap.recycle()
    return this
}

/** One page per color, in A4 format. */
internal fun File.writePdf(colors: List<Int>): File {
    val document = PdfDocument()
    colors.forEachIndexed { index, color ->
        val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
        page.canvas.drawRect(100f, 100f, 495f, 742f, Paint().apply { this.color = color })
        document.finishPage(page)
    }
    outputStream().use { document.writeTo(it) }
    document.close()
    return this
}

internal fun File.writeProtectedPdf(): File = apply { writeBytes(Base64.getDecoder().decode(PROTECTED_PDF)) }

internal fun ImageUri.decode(): Bitmap = requireNotNull(BitmapFactory.decodeFile(file.path)) { "Not an image: $value" }

/** JPEG changes colors slightly. */
internal fun isClose(
    expected: Int,
    actual: Int,
): Boolean =
    listOf(Color::red, Color::green, Color::blue).all { channel ->
        abs(channel(expected) - channel(actual)) <= COLOR_TOLERANCE
    }
