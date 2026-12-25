package com.iscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Debug
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.ImportFileReader
import com.iscan.core.importer.ImportPlan
import com.iscan.core.importer.ImportRun
import com.iscan.core.importer.ImportService
import com.iscan.core.importer.groupFiles
import com.iscan.core.importer.sortedNaturally
import com.iscan.core.importer.toPlan
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ImageOrigin
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportState
import com.iscan.core.model.ImportStore
import com.iscan.core.model.ImportedImage
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

private const val FIRST_WIDTH = 200
private const val PAGES = 200
private const val MEASURE_MS = 20L

/** Several decoded pages, but far below what 200 of them would take: more than 2 GB. */
private const val MAX_MEMORY_GROWTH_BYTES = 200L * 1024 * 1024

/** The import with WorkManager, the real files and the real database, without the screens. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackgroundImportTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @Inject
    lateinit var service: ImportService

    @Inject
    lateinit var store: ImportStore

    @Inject
    lateinit var reader: ImportFileReader

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var documents: DocumentRepository

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun inject() = hilt.inject()

    private suspend fun card(): Category = categories.observeAll().first().first { it.settings.prefix == "carte" }

    /** Named `1.jpg` to `n.jpg`, each recognized by its width. */
    private fun files(count: Int): List<ImageUri> =
        List(count) { index ->
            val file = File(context.cacheDir, "${index + 1}.jpg")
            val bitmap = createBitmap(FIRST_WIDTH + index, FIRST_WIDTH)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ImageUri(file.toUri().toString())
        }

    private suspend fun planOf(
        uris: List<ImageUri>,
        grouping: Grouping,
    ): ImportPlan {
        // The import screen sorts the files too, before it groups them.
        val files =
            reader
                .read(uris)
                .toList()
                .map { (it as Outcome.Success).value }
                .sortedNaturally()
        val preview = groupFiles(files, card().settings, grouping) as Outcome.Success
        return preview.value.toPlan(UUID.randomUUID().toString(), card().id)
    }

    private suspend fun report(): ImportRun =
        withTimeout(9.minutes) { service.current.first { it?.state == ImportState.DONE } }.let(::checkNotNull)

    private suspend fun widths(): List<List<Int>> =
        documents.observeSummaries().first().sortedBy { it.code }.map { summary ->
            checkNotNull(documents.observe(summary.id).first()).parts.map { it.images.single().widthPx - FIRST_WIDTH }
        }

    @Test
    fun aHundredImagesMakeFiftyCardsInOrder() =
        runBlocking {
            val plan = planOf(files(100).reversed(), Grouping.ImagesPerDocument(2))

            assertTrue(service.start(plan) is Outcome.Success)
            val run = report()

            assertEquals(50, run.report.importedDocuments)
            assertEquals(100, run.doneImages)
            assertEquals(List(50) { listOf(2 * it, 2 * it + 1) }, widths())
            assertEquals(100, service.knownFingerprints().size)
            service.dismiss()
            assertEquals(null, service.current.first())
        }

    /** One long book: a single document, its pages in order, and never more than a few of them in memory. */
    @Test
    fun aPdfOfTwoHundredPagesMakesOneBook() =
        runBlocking {
            val book = categories.observeAll().first().first { it.settings.organization == Organization.PAGES }
            val files = reader.read(listOf(pdf(PAGES))).toList().map { (it as Outcome.Success).value }
            val preview = groupFiles(files, book.settings, Grouping.OneFilePerDocument) as Outcome.Success
            val before = Debug.getNativeHeapAllocatedSize()
            var peak = before
            val watch =
                launch(Dispatchers.Default) {
                    while (isActive) {
                        peak = maxOf(peak, Debug.getNativeHeapAllocatedSize())
                        delay(MEASURE_MS)
                    }
                }

            service.start(preview.value.toPlan(UUID.randomUUID().toString(), book.id))
            val run = report()
            watch.cancelAndJoin()

            assertEquals(1, run.report.importedDocuments)
            val summary = documents.observeSummaries().first().single()
            val pages = checkNotNull(documents.observe(summary.id).first()).parts
            // The page number is in the width: 3 pixels per point.
            assertEquals(List(PAGES) { 3 * (FIRST_WIDTH + it) }, pages.map { it.images.single().widthPx })
            assertTrue("Memory grew by ${peak - before} bytes", peak - before < MAX_MEMORY_GROWTH_BYTES)
        }

    private fun pdf(pages: Int): ImageUri {
        val document = PdfDocument()
        repeat(pages) { index ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(FIRST_WIDTH + index, 1_000, index + 1).create())
            page.canvas.drawText("Page ${index + 1}", 20f, 80f, Paint().apply { textSize = 40f })
            document.finishPage(page)
        }
        val file = File(context.cacheDir, "book.pdf")
        file.outputStream().use(document::writeTo)
        document.close()
        return ImageUri(file.toUri().toString())
    }

    /** What a closed application left: one document created then deleted by the user, two still to do. */
    @Test
    fun anInterruptedImportGoesOnWithoutBringingBackADeletedDocument() =
        runBlocking {
            val plan = planOf(files(3), Grouping.OneFilePerDocument)
            store.add(plan.id, plan.toJson())
            val first = plan.files.first()
            val image = ImportedImage(first.uri, ImageOrigin(first.name, first.originalDate, first.sha256))
            val key = plan.documents.first().key
            val saved = store.createDocument(plan.id, key, plan.categoryId, listOf(image)) as Outcome.Success
            documents.delete(setOf(saved.value.documentId))

            service.resume()
            val run = report()

            assertTrue(run.isResumed)
            assertEquals(3, run.report.importedDocuments)
            assertEquals(listOf(listOf(1), listOf(2)), widths())
        }
}
