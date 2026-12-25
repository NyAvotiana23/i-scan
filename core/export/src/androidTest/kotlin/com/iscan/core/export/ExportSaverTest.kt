package com.iscan.core.export

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportState
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class ExportSaverTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "saver")
    private val documents = File(context.filesDir, TestDocuments.FOLDER)
    private val folder = ExportFolder(File(root, "exports"))
    private val lots = listOf("lot-001.zip", "lot-002.zip")
    private val finished =
        ExportOptions(ExportScope.All, ExportContent.FULL_ZIP, columns = null, documentsPerLot = 1, promptId = 1)
            .toStorage("1", OffsetDateTime.now(), waitsForOcr = false)
            .copy(result = StoredResult(lots, documentCount = 2, totalBytes = 6, prompt = ""))

    @Before
    fun prepareAFinishedExport() {
        TestDocuments.refusedName = null
        listOf(root, documents).forEach { it.deleteRecursively() }
        listOf(folder.of("1"), documents).forEach { assertTrue(it.mkdirs()) }
        lots.forEach { File(folder.of("1"), it).writeText("zip") }
    }

    private fun journal() = ExportJournal(File(root, "export.json"), folder)

    private fun files() = lots.map { File(folder.of("1"), it) }

    private fun saved() = documents.list().orEmpty().sorted()

    @Test
    fun savesEveryLotAndForgetsTheCopy() =
        runBlocking {
            val journal = journal().apply { replace(finished) }
            val destination = ExportDestination.Folder(TestDocuments.tree.toString())

            assertEquals(Outcome.Success(Unit), ExportSaver(context, journal).save("1", files(), destination))

            assertEquals(lots, saved())
            assertEquals("zip", File(documents, lots.last()).readText())
            assertNull(journal().current()?.copy)
            assertEquals(true, journal().current()?.isSaved)
        }

    @Test
    fun leavesNothingWhenOneLotIsRefused() =
        runBlocking {
            TestDocuments.refusedName = lots.last()
            val journal = journal().apply { replace(finished) }
            val destination = ExportDestination.Folder(TestDocuments.tree.toString())

            assertTrue(ExportSaver(context, journal).save("1", files(), destination) is Outcome.Failure)

            assertEquals(emptyList<String>(), saved())
            assertNull(journal.current()?.copy)
            assertEquals(false, journal.current()?.isSaved)
        }

    /** What a process killed in the middle of the copy leaves on the phone. */
    @Test
    fun deletesWhatAClosedApplicationWasWriting() =
        runBlocking {
            File(documents, "export.zip").writeText("z")
            val address = TestDocuments.document("export.zip").toString()
            journal().replace(finished.copy(copy = StoredCopy("another process", null, listOf(address))))

            val journal = journal()
            val saver = ExportSaver(context, journal)
            saver.cleanInterrupted(checkNotNull(journal.current()))

            assertEquals(emptyList<String>(), saved())
            val done = journal.state.first() as ExportState.Done
            assertTrue(done.isSaveInterrupted)
            assertEquals(false, done.isDelivered)

            // The user saves again: the message has done its work.
            assertTrue(File(documents, "again.zip").createNewFile())
            val again = ExportDestination.Document(TestDocuments.document("again.zip").toString())
            assertEquals(Outcome.Success(Unit), saver.save("1", files().take(1), again))
            assertEquals(ExportState.Done(done.result, isDelivered = true), journal.state.first())
        }
}
