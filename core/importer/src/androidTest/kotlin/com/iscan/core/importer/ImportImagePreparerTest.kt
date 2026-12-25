package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Debug
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.StepListener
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
        onPageReady: StepListener = { _, _ -> },
    ): Outcome<List<ImageUri>, FailedFile> =
        PdfSession(context).use {
            ImportImagePreparer().prepare(plan, plan.documents.single(), target, it, onPageReady)
        }

    private suspend fun prepareAll(vararg sources: File): List<ImageUri> =
        (prepare(planOf(*sources)) as Outcome.Success).value

    /** `ImageStore` copies and converts them itself: a second conversion would lose quality. */
    @Test
    fun imagesAreReturnedAsTheyAre() =
        runTest {
            val jpeg = File(root, "a.jpg").writeHalfTransparent(Bitmap.CompressFormat.JPEG)
            val png = File(root, "a.png").writeHalfTransparent(Bitmap.CompressFormat.PNG)

            assertEquals(listOf(jpeg.uri, png.uri), prepareAll(jpeg, png))
            assertTrue(target.listFiles().isNullOrEmpty())
        }

    @Test
    fun pagesAlreadyWrittenAreKept() =
        runTest {
            val plan = planOf(File(root, "a.pdf").writePdf(List(3) { Color.RED }))
            prepare(plan)
            File(target, "2.jpg").delete()
            val before = File(target, "0.jpg").readBytes()
            val newPages = mutableListOf<Int>()

            prepare(plan) { count, isNew -> if (isNew) newPages += count }

            assertEquals(listOf(3), newPages)
            assertArrayEquals(before, File(target, "0.jpg").readBytes())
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
            val pdf = File(root, "gone.pdf").writePdf(listOf(Color.RED))
            val plan = planOf(pdf)
            pdf.delete()

            assertEquals(
                Outcome.Failure(FailedFile(pdf.uri, "gone.pdf", ImportError.UNREADABLE)),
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
                prepare(plan) { _, _ -> peak = maxOf(peak, Debug.getNativeHeapAllocatedSize()) } as Outcome.Success

            assertEquals(200, images.value.toSet().size)
            assertTrue("Memory grew by ${peak - before} bytes", peak - before < MAX_MEMORY_GROWTH_BYTES)
        }
}
