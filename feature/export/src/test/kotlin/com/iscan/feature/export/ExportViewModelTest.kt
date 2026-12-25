package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.export.testing.FakeExportService
import com.iscan.core.export.testing.InMemoryExportSettings
import com.iscan.core.export.testing.InMemoryPresetRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportState
import com.iscan.core.model.PresetError
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class ExportViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val service = FakeExportService().apply { overview.value = overview() }
    private val presets = InMemoryPresetRepository()
    private val settings = InMemoryExportSettings()
    private val prompts = promptRepository()
    private val categories = FakeCategoryRepository(sampleCategory(1, "Flyer"), sampleCategory(2, "Livre"))
    private val savedState = SavedStateHandle()

    @Test
    fun exportsEverythingByDefault() =
        runTest {
            val viewModel = viewModel()

            viewModel.export()

            val options = service.started.single()
            assertEquals(ExportScope.All, options.scope)
            assertEquals(ExportContent.FULL_ZIP, options.content)
            assertNull(options.columns)
            assertNull(options.documentsPerLot)
            assertEquals(1L, options.promptId)
            assertEquals(ExportState.Running(0, 12), service.state.value)
        }

    @Test
    fun startsFromTheSelectionOfTheLibrary() =
        runTest {
            savedState["documentIds"] = longArrayOf(4, 5)
            val viewModel = viewModel()

            viewModel.export()

            assertEquals(ExportScope.Selection(setOf(4, 5)), service.started.single().scope)
            assertNull(viewModel.form().presetOptions)
        }

    @Test
    fun selectsThePromptOfTheOnlyCategoryUntilTheUserChooses() =
        runTest {
            val flyers = prompts.create("Flyers", "Texte").value()
            val other = prompts.create("Autre", "Texte").value()
            prompts.setForCategory(1, flyers)
            val viewModel = viewModel()
            assertEquals(1L, viewModel.form().prompt.id)

            service.overview.value = overview(categoryIds = setOf(1))
            assertEquals(flyers, viewModel.form().prompt.id)

            viewModel.edit { it.copy(promptId = other) }
            assertEquals(other, viewModel.form().prompt.id)

            prompts.delete(other)
            assertEquals(flyers, viewModel.form().prompt.id)
        }

    @Test
    fun countsTheLotsOfAZipOnly() =
        runTest {
            val viewModel = viewModel()
            viewModel.edit { it.copy(isSplit = true) }
            viewModel.setDocumentsPerLot(5)
            assertEquals(3, viewModel.form().fileCount)

            viewModel.edit { it.copy(content = ExportContent.CSV) }
            assertEquals(1, viewModel.form().fileCount)
            viewModel.export()
            assertNull(service.started.single().documentsPerLot)
        }

    @Test
    fun asksBeforeExportingUnreadDocuments() =
        runTest {
            service.overview.value = overview(unreadCount = 3)
            val viewModel = viewModel()

            viewModel.export()
            assertEquals(3, (viewModel.dialog.value as ExportDialog.Unread).count)
            assertTrue(service.started.isEmpty())

            viewModel.start(waitForOcr = true)
            assertEquals(ExportState.WaitingForOcr(3), service.state.value)
            assertNull(viewModel.dialog.value)
        }

    @Test
    fun launchesAPresetInOneTap() =
        runTest {
            val viewModel = viewModel()
            viewModel.edit { it.copy(kind = ScopeKind.CATEGORIES, categoryIds = setOf(2), isSplit = true) }
            viewModel.askPresetName()
            viewModel.savePreset("Livres")
            assertNull(viewModel.dialog.value)
            viewModel.edit { ExportDraft(content = ExportContent.TXT) }

            viewModel.launchPreset(presets.presets.value.single())

            val options = service.started.single()
            assertEquals(ExportScope.Categories(setOf(2)), options.scope)
            assertEquals(ExportContent.FULL_ZIP, options.content)
            assertEquals(25, options.documentsPerLot)
        }

    @Test
    fun saysWhenAPresetMatchesNothing() =
        runTest {
            val viewModel = viewModel()
            viewModel.askPresetName()
            viewModel.savePreset("Tout")
            service.overview.value = overview(documentCount = 0)

            viewModel.launchPreset(presets.presets.value.single())

            assertEquals(ExportDialog.Empty, viewModel.dialog.value)
            assertTrue(service.started.isEmpty())
        }

    @Test
    fun refusesAPresetNameAlreadyTaken() =
        runTest {
            val viewModel = viewModel()
            viewModel.askPresetName()
            viewModel.savePreset("Été")
            // A second tap, after the dialog was closed.
            viewModel.savePreset("Été")
            assertNull(viewModel.dialog.value)
            viewModel.askPresetName()
            viewModel.savePreset("ete")

            assertEquals(ExportDialog.NamePreset(PresetError.NAME_TAKEN), viewModel.dialog.value)
            assertEquals(1, presets.presets.value.size)
        }

    @Test
    fun keepsPeriodsInOrder() {
        val first = LocalDate.of(2026, 12, 1)
        val last = LocalDate.of(2026, 12, 5)
        val draft = ExportDraft().withFrom(last).withTo(first)

        assertEquals(first to first, draft.from to draft.to)
        assertEquals(last to last, draft.withFrom(last).let { it.from to it.to })
        assertEquals(null to first, draft.withFrom(null).let { it.from to it.to })
    }

    private fun TestScope.viewModel(): ExportViewModel {
        val viewModel = ExportViewModel(savedState, service, presets, settings, categories, prompts)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        return viewModel
    }

    private suspend fun ExportViewModel.form(): ExportFormState = state.filterNotNull().first()
}
