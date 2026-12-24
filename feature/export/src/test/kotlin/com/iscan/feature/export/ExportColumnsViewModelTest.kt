package com.iscan.feature.export

import com.iscan.core.export.provisional.InMemoryExportSettings
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportColumn.Provided
import com.iscan.core.model.ExportField
import com.iscan.core.ui.testing.MainDispatcherRule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ExportColumnsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val settings =
        InMemoryExportSettings().apply { customFields.value = listOf(ExportField(ExportColumn.Custom(3), "Stand")) }
    private val viewModel by lazy { ExportColumnsViewModel(settings) }

    @Test
    fun leavesOutAColumnButNotTheIdentifier() {
        viewModel.toggle(choice(Provided.DOCUMENT_ID))
        assertNull(settings.settings.value.columns)

        viewModel.toggle(choice(Provided.PATH))
        assertEquals(ExportColumn.defaults(listOf(3)) - Provided.PATH, settings.settings.value.columns)

        // The default choice is stored as such, so that new personal fields join it.
        viewModel.toggle(choice(Provided.PATH))
        assertNull(settings.settings.value.columns)
    }

    @Test
    fun savesTheOrderAndRestoresTheDefaultOne() {
        val stand = choice(ExportColumn.Custom(3))
        assertEquals("Stand", stand.customName)
        val keys = columns().map { it.key }

        viewModel.reorder(listOf(stand.key) + (keys - stand.key))
        assertEquals(
            stand.column,
            settings.settings.value.columns
                ?.first(),
        )

        viewModel.reset()
        assertNull(settings.settings.value.columns)
        assertEquals(keys, columns().map { it.key })
    }

    @Test
    fun forgetsADeletedFieldAndListsTheOthersAfterTheChosenOnes() =
        runTest {
            settings.setColumns(listOf(Provided.LABEL, ExportColumn.Custom(99)))

            val columns = columns()

            assertEquals(listOf(Provided.DOCUMENT_ID, Provided.LABEL), columns.filter { it.isChosen }.map { it.column })
            assertEquals(ExportColumn.defaults(listOf(3)).size, columns.size)
        }

    private fun columns() = viewModel.columns.value.orEmpty()

    private fun choice(column: ExportColumn) = columns().first { it.column == column }
}
