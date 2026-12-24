package com.iscan.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.BatchId
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.PendingScan
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.SearchRepository
import com.iscan.core.model.errorOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val FILTER = "filter"
private const val QUERY = "query"
private const val SELECTION = "selection"
private const val STOP_DELAY_MS = 5_000L

internal data class LibraryState(
    val documents: List<DocumentSummary>,
    /** Every category, to move documents. */
    val categories: List<Category>,
    /** Null shows every document. */
    val filter: Long?,
    /** Search shown by [documents]. */
    val query: String,
    val selection: Set<Long>,
    val refusal: DocumentError?,
) {
    /** Only the categories worth filtering, plus the current one so that it can be left. */
    val filters: List<Category>
        get() = categories.filter { it.documentCount > 0 || it.id == filter }

    /** Without any document, there is nothing to search. */
    val canSearch: Boolean
        get() = query.isNotEmpty() || categories.any { it.documentCount > 0 }

    val isSelecting: Boolean
        get() = selection.isNotEmpty()

    /** Moving a document to its own category would be pointless. */
    val moveTargets: List<Category>
        get() {
            val current = documents.filter { it.id in selection }.map { it.categoryId }.distinct()
            return categories.filterNot { it.id == current.singleOrNull() }
        }
}

private data class Results(
    val documents: List<DocumentSummary>,
    val filter: Long?,
    val query: String,
)

internal data class InterruptedScans(
    val pending: List<PendingScan> = emptyList(),
    val recoveredCount: Int = 0,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class LibraryViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val documents: DocumentRepository,
        categories: CategoryRepository,
        private val recovery: ScanRecovery,
        search: SearchRepository,
    ) : ViewModel() {
        private val filter: StateFlow<Long?> = savedState.getStateFlow(FILTER, null)
        private val selection: StateFlow<LongArray> = savedState.getStateFlow(SELECTION, longArrayOf())
        private val refusal = MutableStateFlow<DocumentError?>(null)

        /** What is typed, at once. [state] follows as soon as the results are there. */
        val query: StateFlow<String> = savedState.getStateFlow(QUERY, "")

        private val results: Flow<Results> =
            combine(filter, query, ::Pair).flatMapLatest { (categoryId, text) ->
                search.search(text, categoryId).map { Results(it, categoryId, text) }
            }

        /** Null while loading. */
        val state: StateFlow<LibraryState?> =
            combine(results, categories.observeAll(), selection, refusal) { found, all, selected, error ->
                // A document deleted elsewhere, or that the search hides, leaves the selection.
                val present = if (selected.isEmpty()) emptySet() else found.documents.mapTo(HashSet()) { it.id }
                LibraryState(
                    documents = found.documents,
                    categories = all,
                    filter = found.filter,
                    query = found.query,
                    selection = selected.filterTo(LinkedHashSet()) { it in present },
                    refusal = error,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        /** Scans whose saving was interrupted, shown until the user has dealt with them. */
        val interrupted: StateFlow<InterruptedScans> =
            combine(recovery.pending, recovery.recovered) { pending, recovered ->
                InterruptedScans(pending, recovered.size)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), InterruptedScans())

        fun retryInterrupted(batchId: BatchId) {
            viewModelScope.launch { recovery.retry(batchId) }
        }

        fun discardInterrupted(batchId: BatchId) {
            viewModelScope.launch { recovery.discard(batchId) }
        }

        fun dismissRecovered() {
            viewModelScope.launch { recovery.dismissRecovered() }
        }

        fun filterBy(categoryId: Long?) {
            clearSelection()
            savedState[FILTER] = categoryId
        }

        fun search(text: String) {
            clearSelection()
            savedState[QUERY] = text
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
                refusal.value = documents.delete(ids).errorOrNull()
                if (refusal.value == null) clearSelection()
            }
        }

        fun moveSelection(categoryId: Long) {
            val ids = state.value?.selection.orEmpty()
            viewModelScope.launch {
                refusal.value = documents.changeCategory(ids, categoryId).errorOrNull()
                if (refusal.value == null) clearSelection()
            }
        }

        fun dismissRefusal() {
            refusal.value = null
        }
    }
