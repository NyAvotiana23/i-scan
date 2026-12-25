package com.iscan.core.export

import com.iscan.core.export.testing.InMemoryPromptRepository
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportState
import com.iscan.core.model.ExportedDocument
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Prompt
import com.iscan.core.model.StorageMonitor
import com.iscan.core.model.StorageUsage
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeFieldRepository
import com.iscan.core.ui.testing.FakeSettingsRepository
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleContent
import com.iscan.core.ui.testing.sampleDocument
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class ExportRunnerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val flyers = sampleCategory(1, "Flyer")
    private val store = FakeExportStore(exported(1), exported(2))
    private val folder by lazy { ExportFolder(File(temporary.root, "exports")) }
    private val saved by lazy { File(temporary.root, "export.json") }
    private val journal by lazy { ExportJournal(saved, folder) }
    private val fields =
        FakeFieldRepository(CustomField(1, "Stand", "stand", CustomFieldDefinition.Keywords(listOf("Stand"))))
    private val runner by lazy { runner(journal) }

    private fun runner(journal: ExportJournal) =
        ExportRunner(
            store = store,
            requests =
                ExportRequests(
                    prompts = InMemoryPromptRepository(Prompt(1, "Recherche", "Le prompt", "Le prompt")),
                    fields = fields,
                    categories = FakeCategoryRepository(flyers),
                ),
            settings = FakeSettingsRepository(),
            journal = journal,
            folder = folder,
            storage = FreeSpace,
        )

    private object FreeSpace : StorageMonitor {
        override suspend fun hasSpaceForScan() = true

        override suspend fun usage() = StorageUsage(0, 0, 0)

        override suspend fun freeBytes() = 1_000_000_000L
    }

    private fun exported(id: Long): ExportedDocument {
        val document = sampleDocument(id, flyers)
        return ExportedDocument(document, sampleContent(document, "Texte $id"), emptyMap(), labelCorrectedAt = null)
    }

    private fun options(
        content: ExportContent = ExportContent.ZIP_WITHOUT_IMAGES,
        scope: ExportScope = ExportScope.Categories(setOf(1)),
        documentsPerLot: Int? = null,
    ) = ExportOptions(scope, content, columns = null, documentsPerLot = documentsPerLot, promptId = 1)

    private suspend fun request(
        options: ExportOptions = options(),
        waitsForOcr: Boolean = false,
        id: String = "1",
    ) = journal.replace(options.toStorage(id, ADDED_AT, waitsForOcr))

    private suspend fun state(journal: ExportJournal = this.journal): ExportState {
        journal.current()
        return journal.state.first()
    }

    private fun names() =
        folder.directory
            .walk()
            .filter { it.isFile && it.name != "plan" }
            .map { it.name }
            .sorted()
            .toList()

    @Test
    fun `exports and keeps the result for the next start`() =
        runBlocking {
            request()

            runner.run()

            val result = (state() as ExportState.Done).result
            assertEquals(listOf("export_20261205_143210_flyers.zip"), result.files.map { it.name })
            assertEquals(2, result.documentCount)
            assertEquals("Le prompt", result.prompt)
            assertEquals(result.files.single().length(), result.totalBytes)
            assertEquals(ExportState.Done(result), state(ExportJournal(saved, folder)))

            // Android may empty the cache at any time.
            folder.directory.deleteRecursively()
            assertEquals(ExportState.Idle, state(ExportJournal(saved, folder)))
        }

    @Test
    fun `starts again once when a document disappears`() =
        runBlocking {
            store.onRead = { id -> if (id == 2L) store.all.value = store.all.value.take(1) }
            request()

            runner.run()

            assertEquals(1, (state() as ExportState.Done).result.documentCount)
        }

    @Test
    fun `gives up when the documents keep changing`() =
        runBlocking {
            var attempts = 0
            store.onRead = {
                attempts++
                error("changed")
            }
            request()

            runner.run()

            assertEquals(ExportState.Failed(ExportError.WRITE_FAILED), state())
            assertEquals(2, attempts)
            assertEquals(emptyList<String>(), names())
        }

    @Test
    fun `says why nothing was exported`() =
        runBlocking {
            store.imageBytes = Long.MAX_VALUE / 2
            request(options(ExportContent.FULL_ZIP))
            runner.run()
            assertEquals(ExportState.Failed(ExportError.NOT_ENOUGH_SPACE), state())

            store.all.value = emptyList()
            request()
            runner.run()
            assertEquals(ExportState.Failed(ExportError.NO_DOCUMENT), state())

            // The file of an image is missing.
            store.imageBytes = 0
            store.all.value = listOf(exported(1))
            request(options(ExportContent.FULL_ZIP))
            runner.run()
            assertEquals(ExportState.Failed(ExportError.WRITE_FAILED), state())
        }

    @Test
    fun `keeps the same file names after the application was closed`() =
        runBlocking {
            request()
            store.onRead = { awaitCancellation() }
            val killed = launch { runner.run() }
            state()
            journal.state.first { it is ExportState.Running && it.imageCount > 0 }
            killed.cancelAndJoin()
            store.onRead = {}

            val reopened = ExportJournal(saved, folder)
            runner(reopened).run()

            assertEquals(listOf("export_20261205_143210_flyers.zip"), names())
            assertTrue(state(reopened) is ExportState.Done)
        }

    @Test
    fun `goes on after the lots already finished`() =
        runBlocking {
            store.all.value = (1L..3L).map(::exported)
            request(options(documentsPerLot = 1))
            store.onRead = { if (it == 3L) awaitCancellation() }
            val stopped = launch { runner.run() }
            journal.state.first { it == ExportState.Running(2, 3) }
            stopped.cancelAndJoin()
            val lots = (1..3).map { "export_20261205_143210_flyers_lot-00$it.zip" }
            assertEquals(lots.take(2), names())

            val read = mutableListOf<Long>()
            store.onRead = { read += it }
            val reopened = ExportJournal(saved, folder)
            runner(reopened).run()

            assertEquals(listOf(3L), read)
            val result = (state(reopened) as ExportState.Done).result
            assertEquals(lots, result.files.map { it.name })
            assertEquals(3, result.documentCount)
        }

    @Test
    fun `starts again when the finished lots no longer match`() =
        runBlocking {
            store.all.value = (1L..3L).map(::exported)
            request(options(documentsPerLot = 1))
            store.onRead = { if (it == 3L) awaitCancellation() }
            val stopped = launch { runner.run() }
            journal.state.first { it == ExportState.Running(2, 3) }
            stopped.cancelAndJoin()

            store.onRead = {}
            store.all.value = store.all.value.drop(1)
            runner.run()

            assertEquals((1..2).map { "export_20261205_143210_flyers_lot-00$it.zip" }, names())
        }

    @Test
    fun `keeps a shared export for an hour, whatever comes next`() =
        runBlocking {
            request(options(ExportContent.CSV))
            runner.run()
            folder.markShared("1")
            request(options(ExportContent.TXT), id = "2")
            runner.run()
            val both = listOf("1.shared", "export_20261205_143210_flyers.csv", "export_20261205_143210_flyers.txt")
            assertEquals(both, names())

            // The one that was not shared goes at once.
            request(options(ExportContent.CSV), id = "3")
            runner.run()
            assertEquals(
                listOf("1", "1.shared", "3"),
                folder.directory
                    .list()
                    .orEmpty()
                    .sorted(),
            )

            assertTrue(File(folder.directory, "1.shared").setLastModified(System.currentTimeMillis() - 3_700_000))
            runner.clean()
            assertEquals(
                listOf("3"),
                folder.directory
                    .list()
                    .orEmpty()
                    .toList(),
            )
        }

    @Test
    fun `leaves out a field that is off everywhere, unless it holds a value of the user`() =
        runBlocking {
            suspend fun header(): String {
                request(options(ExportContent.CSV))
                runner.run()
                return (state() as ExportState.Done)
                    .result.files
                    .single()
                    .readLines()
                    .first()
            }
            assertTrue(";stand;" in header())

            fields.setEnabled(flyers.id, FieldRef.Custom(1), isEnabled = false)
            assertFalse("stand" in header())

            store.manualFields = setOf(FieldRef.Custom(1))
            assertTrue(";stand;" in header())
        }

    @Test
    fun `says that it failed whatever the failure`() =
        runBlocking {
            store.onRead = { throw UnsupportedOperationException() }
            request()

            runner.run()

            assertEquals(ExportState.Failed(ExportError.WRITE_FAILED), state())
        }

    @Test
    fun `waits for the texts`() =
        runBlocking {
            store.unread.value = 3
            request(waitsForOcr = true)
            val export = launch { runner.run() }
            journal.state.first { it == ExportState.WaitingForOcr(3) }

            store.unread.value = 0
            export.join()

            assertTrue(state() is ExportState.Done)
        }

    @Test
    fun `forgets an export cancelled at its very end`() =
        runBlocking {
            request(options(ExportContent.CSV))
            store.onRead = { journal.replace(null) }

            runner.run()
            runner.clean()

            assertEquals(ExportState.Idle, state())
            assertEquals(emptyList<String>(), names())
        }

    @Test
    fun `keeps every kind of choice`() {
        listOf(
            ExportScope.All,
            ExportScope.Categories(setOf(1, 2)),
            ExportScope.Categories(emptySet()),
            ExportScope.Selection(setOf(3)),
            ExportScope.Period(LocalDate.of(2026, 12, 1), null),
            ExportScope.Period(null, null),
        ).forEach { assertEquals(it, it.toStorage().toModel()) }
    }
}
