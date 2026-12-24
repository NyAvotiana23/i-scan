package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Debug
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.time.Duration.Companion.minutes

/** Four decoded pages: far below what 200 pages would take, far above the noise of the measure. */
private const val MAX_MEMORY_GROWTH_BYTES = 100L * 1024 * 1024

@RunWith(AndroidJUnit4::class)
class ImportImagePreparerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "preparer-test")

    // The other WebP constants need a newer Android version than the oldest one supported.
    @Suppress("DEPRECATION")
    private val oldWebp = Bitmap.CompressFormat.WEBP

    private val target = File(root, "target")
    private val book = CategorySettings("Livre", Organization.PAGES, prefix = "livre", folder = "livres")

    @Before
    fun createFolder() {
        root.deleteRecursively()
        root.mkdirs()
    }

    @After
    fun deleteFolder() {
        root.deleteRecursively()
    }

    private suspend fun planOf(vararg sources: File): ImportPlan {
        val files =
            ContentImportFileReader(context).read(sources.map { it.uri }).toList().map { (it as Outcome.Success).value }
        val preview = groupFiles(files, book, Grouping.AllInOneDocument) as Outcome.Success
        return preview.value.toPlan("test", categoryId = 1)
    }

    private suspend fun prepare(
        plan: ImportPlan,
        onImageReady: suspend (Int) -> Unit = {},
    ): Outcome<List<ImageUri>, FailedFile> =
        ImportImagePreparer(context).prepare(plan, plan.documents.single(), target, onImageReady)

    private suspend fun prepareAll(vararg sources: File): List<ImageUri> =
        (prepare(planOf(*sources)) as Outcome.Success).value

    private fun assertRedThenWhite(image: ImageUri) {
        val bitmap = image.decode()
        assertEquals(200 to 100, bitmap.width to bitmap.height)
        assertTrue(isClose(Color.RED, bitmap.getPixel(50, 50)))
        assertTrue(isClose(Color.WHITE, bitmap.getPixel(150, 50)))
        assertEquals(ImportFormat.JPEG, detectFormat(image.file.readBytes()))
    }

    @Test
    fun transparentPngAndWebpGetAWhiteBackground() =
        runTest {
            val png = File(root, "a.png").writeHalfTransparent(Bitmap.CompressFormat.PNG)
            val webp = File(root, "a.webp").writeHalfTransparent(oldWebp)
            val before = listOf(png, webp).map { it.readBytes() }

            val images = prepareAll(png, webp)

            assertEquals(2, images.size)
            images.forEach(::assertRedThenWhite)
            // The files of the user never change.
            assertArrayEquals(before[0], png.readBytes())
            assertArrayEquals(before[1], webp.readBytes())
        }

    @Test
    fun aJpegIsReturnedAsItIs() =
        runTest {
            val jpeg = File(root, "a.jpg").writeHalfTransparent(Bitmap.CompressFormat.JPEG)

            assertEquals(listOf(jpeg.uri), prepareAll(jpeg))
            assertTrue(target.listFiles().isNullOrEmpty())
        }

    @Test
    fun theOrientationIsPassedOn() =
        runTest {
            val png = File(root, "turned.png").writeHalfTransparent(Bitmap.CompressFormat.PNG)
            ExifInterface(png).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }

            assertEquals(90, ExifInterface(prepareAll(png).single().file).rotationDegrees)
        }

    @Test
    fun aLargeImageIsDecodedSmaller() =
        runTest {
            val large =
                File(root, "large.png").writeHalfTransparent(Bitmap.CompressFormat.PNG, width = 6_400, height = 4_000)

            val bitmap = prepareAll(large).single().decode()

            assertEquals(3_200 to 2_000, bitmap.width to bitmap.height)
        }

    @Test
    fun pdfPagesKeepTheirOrderAndGetTheirSize() =
        runTest {
            val colors = listOf(Color.RED, Color.GREEN, Color.BLUE)
            val pdf = File(root, "a.pdf").writePdf(colors)
            val before = pdf.readBytes()

            val bitmaps = prepareAll(pdf).map { it.decode() }

            assertEquals(listOf(3_000, 3_000, 3_000), bitmaps.map { it.height })
            bitmaps.zip(colors).forEach { (bitmap, color) ->
                assertTrue(isClose(color, bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)))
                assertTrue(isClose(Color.WHITE, bitmap.getPixel(10, 10)))
            }
            assertArrayEquals(before, pdf.readBytes())
        }

    @Test
    fun aFileThatDisappearedIsNamed() =
        runTest {
            val png = File(root, "gone.png").writeHalfTransparent(Bitmap.CompressFormat.PNG)
            val plan = planOf(png)
            png.delete()

            assertEquals(
                Outcome.Failure(FailedFile(png.uri, "gone.png", ImportError.UNREADABLE)),
                prepare(plan),
            )
        }

    @Test
    fun aPdfOfTwoHundredPagesDoesNotFillTheMemory() =
        runTest(timeout = 10.minutes) {
            val pdf = File(root, "book.pdf").writePdf(List(200) { Color.BLUE })
            val plan = planOf(pdf)
            val before = Debug.getNativeHeapAllocatedSize()
            var peak = before

            val images =
                prepare(plan) { peak = maxOf(peak, Debug.getNativeHeapAllocatedSize()) } as Outcome.Success

            assertEquals(200, images.value.toSet().size)
            assertTrue("Memory grew by ${peak - before} bytes", peak - before < MAX_MEMORY_GROWTH_BYTES)
        }
}
