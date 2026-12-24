package com.iscan.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.Outcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val FILTER = "filter"
private const val SELECTION = "selection"
private const val STOP_DELAY_MS = 5_000L

internal data class LibraryState(
    val documents: List<DocumentSummary>,
    /** Every category, to move documents. */
    val categories: List<Category>,
    /** Null shows every document. */
    val filter: Long?,
    val selection: Set<Long>,
    val refusal: DocumentError?,
) {
    /** Only the categories worth filtering, plus the current one so that it can be left. */
    val filters: List<Category>
        get() = categories.filter { it.documentCount > 0 || it.id == filter }

    val isSelecting: Boolean
        get() = selection.isNotEmpty()

    /** Moving a document to its own category would be pointless. */
    val moveTargets: List<Category>
        get() {
            val current = documents.filter { it.id in selection }.map { it.categoryId }.distinct()
            return categories.filterNot { it.id == current.singleOrNull() }
        }
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class LibraryViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val documents: DocumentRepository,
        categories: CategoryRepository,
    ) : ViewModel() {
        private val filter: StateFlow<Long?> = savedState.getStateFlow(FILTER, null)
        private val selection: StateFlow<LongArray> = savedState.getStateFlow(SELECTION, longArrayOf())
        private val refusal = MutableStateFlow<DocumentError?>(null)

        /** Null while loading. */
        val state: StateFlow<LibraryState?> =
            combine(
                filter.flatMapLatest { id -> documents.observeSummaries(id) },
                categories.observeAll(),
                filter,
                selection,
                refusal,
            ) { summaries, all, filterId, selected, error ->
                // A document deleted elsewhere leaves the selection.
                val present = if (selected.isEmpty()) emptySet() else summaries.mapTo(HashSet()) { it.id }
                LibraryState(summaries, all, filterId, selected.filterTo(LinkedHashSet()) { it in present }, error)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        fun filterBy(categoryId: Long?) {
            clearSelection()
            savedState[FILTER] = categoryId
        }

        fun toggle(documentId: Long) {
            val current = selection.value.toSet()
            val next = if (documentId in current) current - documentId else current + documentId
            savedState[SELECTION] = next.toLongArray()
        }

        fun clearSelection() {
            savedState[SELECTION] = longArrayOf()
        }

        fun deleteSelection() {
            val ids = state.value?.selection.orEmpty()
            viewModelScope.launch {
                documents.delete(ids)
                clearSelection()
            }
        }

        fun moveSelection(categoryId: Long) {
            val ids = state.value?.selection.orEmpty()
            viewModelScope.launch {
                when (val outcome = documents.changeCategory(ids, categoryId)) {
                    is Outcome.Success -> clearSelection()
                    is Outcome.Failure -> refusal.value = outcome.error
                }
            }
        }

        fun dismissRefusal() {
            refusal.value = null
        }
    }
