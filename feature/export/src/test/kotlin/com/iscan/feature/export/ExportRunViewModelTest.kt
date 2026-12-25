package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.export.testing.FakeExportService
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportState
import com.iscan.core.ui.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.OffsetDateTime

class ExportRunViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val service = FakeExportService()
    private val viewModel by lazy { ExportRunViewModel(SavedStateHandle(), service) }
    private val destination = ExportDestination.Document("content://chosen")

    private fun result(exportedAt: OffsetDateTime = OffsetDateTime.now()) =
        ExportResult(emptyList(), ExportContent.CSV, 1, 0, "", exportedAt)

    @Before
    fun finishAnExport() {
        service.state.value = ExportState.Done(result())
    }

    @Test
    fun tellsAnEarlierExportFromItsOwn() {
        assertTrue(viewModel.isEarlier(result(OffsetDateTime.now().minusMinutes(1))))
        assertFalse(viewModel.isEarlier(result(OffsetDateTime.now().plusSeconds(1))))
    }

    @Test
    fun savesThenLeavesWithoutAsking() {
        viewModel.save(destination)

        assertEquals(listOf(destination), service.destinations)
        assertEquals(SaveState.Saved, viewModel.saving.value)
        assertTrue((viewModel.state.value as ExportState.Done).isDelivered)
    }

    @Test
    fun saysWhenSavingFails() {
        service.refusal = ExportError.NOT_ENOUGH_SPACE

        viewModel.save(destination)

        assertEquals(SaveState.Failed(ExportError.NOT_ENOUGH_SPACE), viewModel.saving.value)
        assertFalse((viewModel.state.value as ExportState.Done).isDelivered)
    }

    @Test
    fun forgetsTheResultOnceClosed() {
        service.state.value = ExportState.Failed(ExportError.WRITE_FAILED)

        viewModel.dismiss()

        assertEquals(ExportState.Idle, viewModel.state.value)
    }
}
