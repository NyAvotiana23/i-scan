package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class ImportFileReaderTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val created = mutableListOf<File>()
    private val reader = ContentImportFileReader(context)

    private fun newFile(name: String): File = File(context.cacheDir, name).also { created += it }

    private suspend fun read(uris: List<ImageUri>): List<Outcome<ImportFile, FailedFile>> = reader.read(uris).toList()

    private suspend fun readOne(uri: ImageUri): ImportFile = (read(listOf(uri)).single() as Outcome.Success).value

    private suspend fun errorOf(file: File): ImportError =
        (read(listOf(file.uri)).single() as Outcome.Failure).error.error

    @After
    fun deleteFiles() = created.forEach { it.delete() }

    @Test
    fun theFormatComesFromTheContent() =
        runTest {
            val png = newFile("photo.jpg").writeHalfTransparent(Bitmap.CompressFormat.PNG)

            val file = readOne(png.uri)

            assertEquals(ImportFormat.PNG, file.format)
            assertEquals("photo.jpg", file.name)
            assertEquals(png.length(), file.sizeBytes)
            assertEquals(1, file.pageCount)
        }

    @Test
    fun theFingerprintIsTheOneOfTheWholeFile() =
        runTest {
            // Longer than the header and the buffer. Bytes after the end of a JPEG are ignored by decoders.
            val file = newFile("long.jpg").writeHalfTransparent(Bitmap.CompressFormat.JPEG)
            file.appendBytes(ByteArray(200_000) { it.toByte() })
            val expected =
                java.security.MessageDigest
                    .getInstance("SHA-256")
                    .digest(file.readBytes())
                    .joinToString("") { "%02x".format(it) }

            assertEquals(expected, readOne(file.uri).sha256)
        }

    @Test
    fun theDateOfThePhotoIsRead() =
        runTest {
            val photo = newFile("dated.jpg").writeHalfTransparent(Bitmap.CompressFormat.JPEG)
            assertNull(readOne(photo.uri).originalDate)
            ExifInterface(photo).apply {
                setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2020:02:03 04:05:06")
                setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, "+03:00")
                saveAttributes()
            }

            assertEquals(OffsetDateTime.parse("2020-02-03T04:05:06+03:00"), readOne(photo.uri).originalDate)
        }

    @Test
    fun aPdfGivenAsAStreamIsRead() =
        runTest {
            val pdf = newFile("stream.pdf").writePdf(List(3) { Color.BLUE })

            val file = readOne(ImageUri(StreamProvider.uriOf(pdf)))

            assertEquals(3, file.pageCount)
            assertEquals(ImportFormat.PDF, file.format)
            assertEquals("Name given by the provider", file.name)
            assertEquals(Instant.ofEpochMilli(StreamProvider.MODIFIED_MILLIS), file.originalDate?.toInstant())
        }

    @Test
    fun eachProblemHasItsOwnError() =
        runTest {
            assertEquals(ImportError.UNSUPPORTED_FORMAT, errorOf(newFile("a.jpg").apply { writeText("some text") }))
            assertEquals(ImportError.UNREADABLE, errorOf(newFile("empty.jpg").apply { writeText("") }))
            assertEquals(ImportError.UNREADABLE, errorOf(newFile("missing.jpg")))
            assertEquals(ImportError.UNREADABLE, errorOf(newFile("b.png").apply { writeBytes(PNG_START) }))
            assertEquals(ImportError.PDF_DAMAGED, errorOf(newFile("c.pdf").apply { writeText("%PDF-1.4\nbroken") }))
            assertEquals(ImportError.PDF_PROTECTED, errorOf(newFile("d.pdf").writeProtectedPdf()))
        }

    @Test
    fun anErrorDoesNotStopTheOtherFiles() =
        runTest {
            val good = newFile("good.png").writeHalfTransparent(Bitmap.CompressFormat.PNG)
            val damaged = newFile("damaged.pdf").apply { writeText("%PDF-1.4\nbroken") }
            val unknown = ImageUri("content://com.iscan.unknown/file")

            val results = read(listOf(damaged.uri, unknown, good.uri, good.uri))

            // The file chosen twice is only read once.
            assertEquals(listOf(false, false, true), results.map { it is Outcome.Success })
        }

    private companion object {
        val PNG_START = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0)
    }
}
