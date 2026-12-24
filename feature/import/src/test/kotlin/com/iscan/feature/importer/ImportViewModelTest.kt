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

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val category = sampleCategory(1, "Carte")
    private val files = Array(4) { sampleImage("scan $it.jpg") }
    private val uris = files.map { it.uri.value }
    private val service = FakeImportService()
    private val savedState = SavedStateHandle()

    private fun TestScope.viewModel(
        savedState: SavedStateHandle = this@ImportViewModelTest.savedState,
    ): ImportViewModel {
        val viewModel =
            ImportViewModel(savedState, FakeImportFileReader(*files), service, FakeCategoryRepository(category))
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
            assertEquals(ImportUiState.ChoosingCategory(listOf(category)), viewModel.state.value)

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

            val restored = viewModel(SavedStateHandle(mapOf(DRAFT_KEY to savedState.get<ByteArray>(DRAFT_KEY))))

            assertEquals(before, restored.state.value)
        }

    @Test
    fun `files are read again when the application was closed meanwhile`() =
        runTest {
            val saved = ImportDraft(pendingUris = uris).toBytes()

            val viewModel = viewModel(SavedStateHandle(mapOf(DRAFT_KEY to saved)))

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

            assertEquals(StorageError.NOT_ENOUGH_SPACE, viewModel.refusal.value)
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
}
