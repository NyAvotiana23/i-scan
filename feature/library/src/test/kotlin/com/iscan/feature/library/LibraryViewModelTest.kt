package com.iscan.feature.library

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.PendingScan
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.FakeScanRecovery
import com.iscan.core.ui.testing.FakeSearchRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleDocument
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class LibraryViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val card = sampleCategory(1, "Carte", usageCount = 2)
    private val flyer = sampleCategory(2, "Flyer", usageCount = 1)
    private val empty = sampleCategory(3, "Livre")
    private val documents =
        FakeDocumentRepository(
            sampleDocument(1, card),
            sampleDocument(2, card),
            sampleDocument(3, flyer),
            categories = listOf(card, flyer, empty),
        )
    private val recovery = FakeScanRecovery()
    private val twoPending =
        listOf(
            PendingScan(BatchId("a"), DocumentError.NotFound),
            PendingScan(BatchId("b"), DocumentError.CategoryNotFound),
        )
    private val viewModel by lazy {
        LibraryViewModel(
            SavedStateHandle(),
            documents,
            FakeCategoryRepository(card, flyer, empty),
            recovery,
            FakeSearchRepository(documents),
        )
    }

    private suspend fun stateWhen(condition: (LibraryState) -> Boolean) =
        viewModel.state.filterNotNull().first(condition)

    @Test
    fun listsDocumentsAndUsefulFilters() =
        runTest {
            val state = stateWhen { true }

            assertEquals(listOf(3L, 2L, 1L), state.documents.map { it.id })
            assertEquals(listOf(card, flyer), state.filters)
        }

    @Test
    fun filtersByCategory() =
        runTest {
            viewModel.filterBy(flyer.id)

            assertEquals(listOf(3L), stateWhen { it.documents.size == 1 }.documents.map { it.id })
        }

    @Test
    fun searchesInsideTheChosenCategory() =
        runTest {
            viewModel.search("carte-002")
            assertEquals(listOf(2L), stateWhen { it.query == "carte-002" }.documents.map { it.id })

            viewModel.filterBy(flyer.id)
            assertEquals(emptyList<Long>(), stateWhen { it.filter == flyer.id }.documents.map { it.id })

            viewModel.search("")
            assertEquals(listOf(3L), stateWhen { it.query.isEmpty() }.documents.map { it.id })
        }

    @Test
    fun deletesTheSelection() =
        runTest {
            viewModel.toggle(1)
            viewModel.toggle(2)
            stateWhen { it.selection == setOf(1L, 2L) }

            viewModel.deleteSelection()

            assertEquals(listOf(3L), stateWhen { !it.isSelecting }.documents.map { it.id })
        }

    @Test
    fun forgetsSelectedDocumentsThatDisappear() =
        runTest {
            viewModel.toggle(1)
            stateWhen { it.isSelecting }

            documents.delete(setOf(1))

            assertFalse(stateWhen { it.documents.size == 2 }.isSelecting)
        }

    @Test
    fun retriesOneInterruptedScanAtATime() =
        runTest {
            recovery.pending.value = twoPending

            viewModel.retryInterrupted(BatchId("b"))

            val interrupted = viewModel.interrupted.first { it.recoveredCount == 1 }
            assertEquals(twoPending.take(1), interrupted.pending)
        }

    @Test
    fun givesUpOnlyTheChosenScan() =
        runTest {
            recovery.pending.value = twoPending

            viewModel.discardInterrupted(BatchId("a"))

            assertEquals(listOf(BatchId("a")), recovery.discarded)
            assertEquals(twoPending.drop(1), viewModel.interrupted.first { it.pending.size == 1 }.pending)
        }

    @Test
    fun keepsTheSelectionWhenAMoveIsRefused() =
        runTest {
            viewModel.toggle(1)
            assertEquals(listOf(flyer, empty), stateWhen { it.isSelecting }.moveTargets)
            documents.refusal = DocumentError.FaceLimitExceeded(1, emptyList())

            viewModel.moveSelection(flyer.id)

            assertEquals(setOf(1L), stateWhen { it.refusal != null }.selection)
        }
}
