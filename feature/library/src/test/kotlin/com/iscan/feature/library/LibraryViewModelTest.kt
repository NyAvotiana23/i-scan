package com.iscan.feature.library

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.model.PendingScan
import com.iscan.core.model.SearchScope
import com.iscan.core.model.Tag
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.FakeFolderRepository
import com.iscan.core.ui.testing.FakeScanRecovery
import com.iscan.core.ui.testing.FakeSearchRepository
import com.iscan.core.ui.testing.FakeTagRepository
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
    private val scans by lazy { InterruptedViewModel(recovery) }
    private val twoPending =
        listOf(
            PendingScan(BatchId("a"), DocumentError.NotFound),
            PendingScan(BatchId("b"), DocumentError.CategoryNotFound),
        )
    private val tags =
        FakeTagRepository(
            Tag(1, "Clients", parentId = null),
            Tag(2, "Lyon", parentId = 1),
            Tag(3, "Urgent", parentId = null),
            assignments = mapOf(1L to setOf(2L), 2L to setOf(1L, 3L)),
        )
    private val viewModel by lazy {
        LibraryViewModel(
            // The documents in no folder: the list of folders shows none.
            SavedStateHandle(mapOf("folder" to UNFILED)),
            documents,
            FakeCategoryRepository(card, flyer, empty),
            FakeSearchRepository(documents),
            tags,
            FakeFolderRepository(),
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
            viewModel.query.filterBy(flyer.id)

            assertEquals(listOf(3L), stateWhen { it.documents.size == 1 }.documents.map { it.id })
        }

    @Test
    fun searchesInsideTheChosenCategory() =
        runTest {
            viewModel.query.search("carte-002")
            assertEquals(listOf(2L), stateWhen { it.query == "carte-002" }.documents.map { it.id })

            viewModel.query.filterBy(flyer.id)
            assertEquals(emptyList<Long>(), stateWhen { it.filter == flyer.id }.documents.map { it.id })

            viewModel.query.search("")
            assertEquals(listOf(3L), stateWhen { it.query.isEmpty() }.documents.map { it.id })
        }

    @Test
    fun filtersByTagWithItsChildrenAndByAllOfThem() =
        runTest {
            viewModel.query.toggleTag(1)
            val tagged = stateWhen { it.isFiltered }
            assertEquals(listOf(2L, 1L), tagged.documents.map { it.id })
            assertEquals(listOf("Clients", "Urgent"), tagged.tags.namesOf(2))

            viewModel.query.toggleTag(3)
            assertEquals(listOf(2L), stateWhen { it.tags.chosen.size == 2 }.documents.map { it.id })

            // A deleted tag no longer hides anything.
            tags.delete(3)
            assertEquals(listOf(2L, 1L), stateWhen { it.tags.all.size == 2 }.documents.map { it.id })

            viewModel.query.showAll()
            assertEquals(3, stateWhen { !it.isFiltered }.documents.size)
        }

    @Test
    fun searchesInOneKindOfInformation() =
        runTest {
            viewModel.query.search("carte-002")
            viewModel.query.searchIn(SearchScope.COMPANY)

            assertEquals(emptyList<Long>(), stateWhen { it.scope == SearchScope.COMPANY }.documents.map { it.id })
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

            scans.retry(BatchId("b"))

            val interrupted = scans.interrupted.first { it.recoveredCount == 1 }
            assertEquals(twoPending.take(1), interrupted.pending)
        }

    @Test
    fun givesUpOnlyTheChosenScan() =
        runTest {
            recovery.pending.value = twoPending

            scans.discard(BatchId("a"))

            assertEquals(listOf(BatchId("a")), recovery.discarded)
            assertEquals(twoPending.drop(1), scans.interrupted.first { it.pending.size == 1 }.pending)
        }

    @Test
    fun keepsTheSelectionWhenAMoveIsRefused() =
        runTest {
            viewModel.toggle(1)
            assertEquals(listOf(flyer, empty), stateWhen { it.isSelecting }.moveTargets)
            documents.refusal = DocumentError.NotFound

            viewModel.moveSelection(flyer.id)

            assertEquals(setOf(1L), stateWhen { it.refusal != null }.selection)
        }
}
