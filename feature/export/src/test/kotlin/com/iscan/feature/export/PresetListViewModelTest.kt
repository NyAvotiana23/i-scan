package com.iscan.feature.export

import com.iscan.core.export.provisional.InMemoryPresetRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.PresetError
import com.iscan.core.model.PresetOptions
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PresetListViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val presets = InMemoryPresetRepository()
    private val viewModel by lazy { PresetListViewModel(presets, FakeCategoryRepository()) }
    private val options = PresetOptions(null, ExportContent.CSV, null, null, null)

    @Test
    fun renamesAndDeletes() =
        runTest {
            presets.create("Tableau", options)
            presets.create("Mois", options)
            val preset = presets.presets.value.first { it.name == "Tableau" }

            viewModel.open(PresetDialog.Rename(preset))
            viewModel.rename(preset, "mois")
            assertEquals(PresetDialog.Rename(preset, PresetError.NAME_TAKEN), viewModel.dialog.value)

            viewModel.rename(preset, "Semaine")
            assertNull(viewModel.dialog.value)
            assertEquals(listOf("Mois", "Semaine"), presets.presets.value.map { it.name })

            presets.presets.value.forEach(viewModel::delete)
            assertTrue(presets.presets.value.isEmpty())
        }
}
