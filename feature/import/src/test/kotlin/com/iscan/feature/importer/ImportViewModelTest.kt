package com.iscan.feature.importer

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.importer.FakeImportFileReader
import com.iscan.core.importer.FakeImportService
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.sampleImage
import com.iscan.core.model.StorageError
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val drafts by lazy { DraftStore(folder.root, Dispatchers.Main) }
    private val category = sampleCategory(1, "Carte")
    private val other = sampleCategory(2, "Flyer")
    private val files = Array(4) { sampleImage("scan $it.jpg") }
    private val uris = files.map { it.uri.value }
    private val service = FakeImportService()
    private val savedState = SavedStateHandle()

    private fun TestScope.viewModel(
        savedState: SavedStateHandle = this@ImportViewModelTest.savedState,
    ): ImportViewModel {
        val viewModel =
            ImportViewModel(
                savedState,
                drafts,
                FakeImportFileReader(*files),
                service,
                FakeCategoryRepository(category, other),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        return viewModel
    }

    private fun ImportViewModel.preview() = state.value as ImportUiState.Previewing

    @Test
    fun `an import goes from the files to the report`() =
        runTest {
            val viewModel = viewModel()
            assertEquals(ImportUiState.ChoosingFiles, viewModel.state.value)

            viewModel.onFilesChosen(uris + "content://test/broken")
            assertEquals(ImportUiState.ChoosingCategory(listOf(category, other)), viewModel.state.value)

            viewModel.chooseCategory(category)
            viewModel.group(Grouping.ImagesPerDocument(2), pdfPagesPerDocument = null)
            // The broken file comes first and keeps its place: 0, 1 and 2, then 3.
            assertEquals(
                3,
                viewModel
                    .preview()
                    .draft.preview
                    ?.documents
                    ?.size,
            )

            viewModel.start()
            viewModel.start()
            assertEquals(1, service.plans.size)
            assertEquals(
                listOf("content://test/broken"),
                service.plans
                    .single()
                    .failedFiles
                    .map { it.uri.value },
            )
            service.advance(doneImages = 3)
            assertEquals(3, (viewModel.state.value as ImportUiState.Running).run.doneImages)

            service.finish(importedDocuments = 3)
            assertEquals(3, (viewModel.state.value as ImportUiState.Finished).run.report.importedDocuments)
            viewModel.finish()
            assertEquals(ImportUiState.Closed, viewModel.state.value)
            assertEquals(null, service.current.first())
        }

    @Test
    fun `leaving the picker without a choice changes nothing`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(emptyList())
            assertEquals(ImportUiState.ChoosingFiles, viewModel.state.value)
        }

    @Test
    fun `unreadable files are explained`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(listOf("content://test/broken"))
            assertTrue(viewModel.state.value is ImportUiState.NothingReadable)
            viewModel.back()
            assertEquals(ImportUiState.ChoosingFiles, viewModel.state.value)
        }

    @Test
    fun `the preview comes back after Android closed the application`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(uris)
            viewModel.chooseCategory(category)
            viewModel.edit { it.removeDocument(0) }
            val before = viewModel.preview()
            advanceTimeBy(SAVE_DELAY_MS + 1)
            runCurrent()

            val restored = viewModel(SavedStateHandle(mapOf(DRAFT_KEY to savedState.get<String>(DRAFT_KEY))))

            assertEquals(before, restored.state.value)
        }

    @Test
    fun `files are read again when the application was closed meanwhile`() =
        runTest {
            drafts.save("closed", ImportDraft(pendingUris = uris))

            val viewModel = viewModel(SavedStateHandle(mapOf(DRAFT_KEY to "closed")))

            assertTrue(viewModel.state.value is ImportUiState.ChoosingCategory)
        }

    @Test
    fun `an import in progress is shown first and goes on without the screen`() =
        runTest {
            viewModel().run {
                onFilesChosen(uris)
                chooseCategory(category)
                start()
            }

            val second = viewModel(SavedStateHandle())
            assertTrue(second.state.value is ImportUiState.Running)
            second.back()

            assertEquals(ImportUiState.Closed, second.state.value)
            assertTrue(service.current.value != null)
        }

    @Test
    fun `a full phone is explained and the preview is kept`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(uris)
            viewModel.chooseCategory(category)
            val before = viewModel.preview()
            service.refusal = StorageError.NOT_ENOUGH_SPACE

            viewModel.start()

            assertEquals(ImportRefusal.Storage(StorageError.NOT_ENOUGH_SPACE), viewModel.refusal.value)
            assertEquals(before, viewModel.state.value)
            service.refusal = null
            viewModel.refusal.value = null
            viewModel.start()
            assertTrue(viewModel.state.value is ImportUiState.Running)
        }

    @Test
    fun `going back returns to the category without losing the preview`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(uris)
            viewModel.chooseCategory(category)
            viewModel.edit { it.removeDocument(0) }
            val before = viewModel.preview()

            viewModel.back()
            assertTrue(viewModel.state.value is ImportUiState.ChoosingCategory)
            viewModel.chooseCategory(category)

            assertEquals(before, viewModel.state.value)
        }

    @Test
    fun `a second import is refused and can be started later`() =
        runTest {
            val first = viewModel()
            val second = viewModel(SavedStateHandle())
            for (viewModel in listOf(first, second)) {
                viewModel.onFilesChosen(uris)
                viewModel.chooseCategory(category)
            }
            first.start()
            second.start()
            assertEquals(ImportRefusal.OtherImport, second.refusal.value)
            assertEquals(1, service.plans.size)

            service.finish(importedDocuments = 4)
            second.finish()

            assertTrue(second.state.value is ImportUiState.Previewing)
            second.start()
            assertEquals(2, service.plans.size)
        }

    @Test
    fun `a full phone suspends the import until the user goes on`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(uris)
            viewModel.chooseCategory(category)
            viewModel.start()

            service.suspendForSpace()
            assertTrue(viewModel.state.value is ImportUiState.Suspended)

            viewModel.control { retry() }
            assertTrue(viewModel.state.value is ImportUiState.Running)
        }

    @Test
    fun `leaving a preview changed by hand must be confirmed`() =
        runTest {
            val viewModel = viewModel()
            viewModel.onFilesChosen(uris)
            viewModel.chooseCategory(category)
            viewModel.back()
            assertEquals(null, (viewModel.state.value as ImportUiState.ChoosingCategory).editedCategoryId)

            viewModel.chooseCategory(category)
            viewModel.edit { it.removeDocument(0) }
            viewModel.back()

            assertEquals(category.id, (viewModel.state.value as ImportUiState.ChoosingCategory).editedCategoryId)
        }

    @Test
    fun `a damaged draft is forgotten and old ones are deleted`() =
        runTest {
            folder.newFile("old.json").writeText("{}")
            folder.newFile("damaged.json").writeText("{")

            val viewModel = viewModel(SavedStateHandle(mapOf(DRAFT_KEY to "damaged")))

            assertEquals(ImportUiState.ChoosingFiles, viewModel.state.value)
            assertEquals(
                listOf("damaged.json"),
                folder.root
                    .list()
                    .orEmpty()
                    .toList(),
            )
        }
}
