package com.iscan.core.export

import com.iscan.core.export.testing.InMemoryPromptRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportState
import com.iscan.core.model.ExportedDocument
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
    private val runner by lazy { runner(journal) }

    private fun runner(journal: ExportJournal) =
        ExportRunner(
            store = store,
            requests =
                ExportRequests(
                    prompts = InMemoryPromptRepository(Prompt(1, "Recherche", "Le prompt", "Le prompt")),
                    fields = FakeFieldRepository(),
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
    ) = ExportOptions(scope, content, columns = null, documentsPerLot = null, promptId = 1)

    private suspend fun request(
        options: ExportOptions = options(),
        waitsForOcr: Boolean = false,
    ) = journal.replace(options.toStorage("1", ADDED_AT, waitsForOcr))

    private suspend fun state(journal: ExportJournal = this.journal): ExportState {
        journal.current()
        return journal.state.first()
    }

    private fun names() =
        folder.directory
            .list()
            .orEmpty()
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
            folder.clear()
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
