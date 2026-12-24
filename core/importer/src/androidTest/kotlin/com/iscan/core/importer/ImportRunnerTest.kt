package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportState
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Order, interruptions and failures of the work; the database has its own tests. */
@RunWith(AndroidJUnit4::class)
class ImportRunnerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "runner-test")
    private val temporary = File(context.cacheDir, "import")
    private val store = MemoryImportStore()
    private val runner = ImportRunner(context, ImportImagePreparer(), store, UriGrants(context))
    private val book = CategorySettings("Livre", Organization.PAGES, prefix = "livre", folder = "livres")

    @Before
    fun createFolder() {
        deleteFolders()
        root.mkdirs()
    }

    @After
    fun deleteFolders() {
        root.deleteRecursively()
        temporary.deleteRecursively()
    }

    private fun pdf(name: String) = File(root, name).writePdf(listOf(Color.RED, Color.GREEN))

    private fun image(name: String) = File(root, name).writeHalfTransparent(Bitmap.CompressFormat.PNG)

    /** One document per file. */
    private suspend fun begin(vararg sources: File): ImportPlan = begin(sources.map { it.uri }, book)

    private suspend fun begin(
        uris: List<ImageUri>,
        settings: CategorySettings,
    ): ImportPlan {
        val files = ContentImportFileReader(context).read(uris).toList().map { (it as Outcome.Success).value }
        val preview = groupFiles(files, settings, Grouping.OneFilePerDocument, pdfPagesPerDocument = 1)
        val plan = (preview as Outcome.Success).value.toPlan("test", categoryId = 1)
        store.add(plan.id, plan.toJson())
        return plan
    }

    private fun failures(): List<ImportFailure?> =
        store.import.value
            ?.results
            .orEmpty()
            .map { it.failure }

    @Test
    fun everyDocumentIsCreatedWithItsOriginThenNothingIsLeft() =
        runTest {
            val plan = begin(image("a.png"), pdf("b.pdf"))

            assertTrue(runner.run())

            assertEquals(ImportState.DONE, store.import.value?.state)
            assertEquals(listOf(1, 2), store.created.map { it.size })
            assertEquals(
                listOf("a.png", "b.pdf", "b.pdf"),
                store.created.flatten().map { it.origin.fileName },
            )
            assertEquals(
                plan.files.map { it.sha256 }.toSet(),
                store.created
                    .flatten()
                    .map { it.origin.sha256 }
                    .toSet(),
            )
            assertTrue(temporary.listFiles().isNullOrEmpty())
        }

    @Test
    fun aFailureDoesNotStopTheOtherDocuments() =
        runTest {
            val gone = pdf("b.pdf")
            begin(image("a.png"), gone, image("c.png"), image("d.png"))
            gone.delete()
            store.onCreate = { key ->
                DocumentError
                    .Storage(StorageError.UNREADABLE_IMAGE, missingImages = listOf(1))
                    .takeIf { key == "test-2" }
            }

            runner.run()

            val unreadable = ImportError.UNREADABLE.name
            assertEquals(
                listOf(
                    null,
                    ImportFailure(unreadable, gone.uri.value),
                    ImportFailure(unreadable, File(root, "c.png").uri.value),
                    null,
                ),
                failures(),
            )
            assertEquals(ImportState.DONE, store.import.value?.state)
        }

    @Test
    fun anImportStoppedByAndroidKeepsItsPagesAndGoesOn() =
        runTest {
            begin(image("a.png"), pdf("b.pdf"))
            store.onCreate = { if (it == "test-1") throw CancellationException("Stopped") else null }
            runCatching { runner.run() }

            assertEquals(0, store.attempts)
            assertEquals(ImportState.RUNNING, store.import.value?.state)
            assertEquals(2, File(temporary, "test/test-1").listFiles()?.size)

            store.onCreate = { null }
            runner.run()

            assertEquals(listOf(null, null), failures())
            assertEquals(2, store.created.size)
        }

    /** Like a cloud application: the file is gone after the first document, so it was read once only. */
    @Test
    fun aPdfCutInSeveralDocumentsIsOnlyOpenedOnce() =
        runTest {
            val pdf = File(context.cacheDir, "stream.pdf").writePdf(listOf(Color.RED, Color.GREEN, Color.BLUE))
            val card = CategorySettings("Carte", Organization.FACES, prefix = "carte", folder = "cartes", maxFaces = 1)
            begin(listOf(ImageUri(StreamProvider.uriOf(pdf))), card)
            store.onCreate = {
                pdf.delete()
                null
            }

            runner.run()

            assertEquals(listOf(null, null, null), failures())
        }

    @Test
    fun aFullPhoneSuspendsTheImportUntilTheUserMakesRoom() =
        runTest {
            begin(image("a.png"), image("b.png"), image("c.png"))
            store.onCreate = { key ->
                DocumentError.Storage(StorageError.NOT_ENOUGH_SPACE).takeIf { key == "test-1" }
            }

            assertTrue(runner.run())

            assertEquals(ImportState.SUSPENDED, store.import.value?.state)
            assertEquals(listOf(null), failures())
            assertTrue(temporary.listFiles().isNullOrEmpty())
            assertTrue(runner.run())
            assertEquals(1, store.created.size)

            store.onCreate = { null }
            store.reopen("test")
            runner.run()

            assertEquals(ImportState.DONE, store.import.value?.state)
            assertEquals(listOf(null, null, null), failures())
        }

    @Test
    fun theProgressCountsTheCopyToo() =
        runTest {
            begin(pdf("b.pdf"))
            var beforeCopy = -1
            store.onStart = { beforeCopy = runner.progress.value?.images ?: -1 }

            runner.run()

            // Two pages drawn out of six steps, then everything is copied and converted.
            assertEquals(0, beforeCopy)
            assertEquals(DocumentProgress("test-0", 2), runner.progress.value)
        }

    @Test
    fun aDocumentThatStopsTheApplicationEachTimeIsGivenUp() =
        runTest {
            begin(image("a.png"), image("b.png"))
            store.attempts = ImportConfig.MAX_ATTEMPTS

            runner.run()

            assertEquals(listOf(ImportFailure(ImportError.INTERRUPTED.name, uri = null), null), failures())
        }

    @Test
    fun anImportThatIsOverIsLeftAlone() =
        runTest {
            begin(image("a.png"))
            store.close("test", ImportState.CANCELLED)

            assertTrue(runner.run())

            assertEquals(0, store.created.size)
            assertEquals(ImportState.CANCELLED, store.import.value?.state)
        }
}
