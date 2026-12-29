package com.iscan.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.Folder
import com.iscan.core.model.FolderRepository
import com.iscan.core.model.PendingScan
import com.iscan.core.model.SearchRepository
import com.iscan.core.model.SearchScope
import com.iscan.core.model.Tag
import com.iscan.core.model.TagRepository
import com.iscan.core.model.errorOrNull
import com.iscan.core.model.withDescendants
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
    /** Where [query] is searched. */
    val scope: SearchScope,
    val tags: TagFilter,
    val folders: FolderView,
) {
    /** Only the categories worth filtering, plus the current one so that it can be left. */
    val filters: List<Category>
        get() = categories.filter { it.documentCount > 0 || it.id == filter }

    /** Without any document, there is nothing to search. */
    val canSearch: Boolean
        get() = query.isNotEmpty() || categories.any { it.documentCount > 0 }

    val isFiltered: Boolean
        get() = filter != null || tags.chosen.isNotEmpty()

    val isSelecting: Boolean
        get() = selection.isNotEmpty()

    /** Moving a document to its own category would be pointless. */
    val moveTargets: List<Category>
        get() {
            val current = documents.filter { it.id in selection }.map { it.categoryId }.distinct()
            return categories.filterNot { it.id == current.singleOrNull() }
        }
}

/** Tags, and those that the documents must have. */
internal data class TagFilter(
    val all: List<Tag>,
    private val assignments: Map<Long, Set<Long>>,
    /** A document must have each of them, or a tag under it. */
    val chosen: Set<Long>,
) {
    private val accepted = chosen.map(all::withDescendants)

    fun accepts(documentId: Long): Boolean {
        val own = assignments[documentId].orEmpty()
        return accepted.all { tags -> tags.any { it in own } }
    }

    fun namesOf(documentId: Long): List<String> {
        val own = assignments[documentId] ?: return emptyList()
        return all.filter { it.id in own }.map { it.name }
    }
}

/** Folders, and where the library is among them. */
internal data class FolderView(
    val all: List<Folder>,
    /** Null for the list of folders, [UNFILED] for the documents in none. */
    val current: Long?,
    val places: Map<Long, Long>,
    /** Documents in no folder, wherever the search found them. */
    val unfiledCount: Int,
) {
    val currentFolder: Folder?
        get() = all.firstOrNull { it.id == current }

    /** Folders shown above the documents. */
    val children: List<Folder>
        get() = if (current == UNFILED) emptyList() else all.filter { it.parentId == current }

    /** Folders inside [folderId], at any depth, and itself. */
    fun withDescendants(folderId: Long): Set<Long> {
        val found = mutableSetOf(folderId)
        while (true) {
            val more = all.filter { it.parentId in found && it.id !in found }.ifEmpty { return found }
            more.mapTo(found) { it.id }
        }
    }

    /** Each folder below its parent, with its depth, for a choice in a list. */
    fun tree(
        parentId: Long? = null,
        depth: Int = 0,
    ): List<Pair<Folder, Int>> =
        all.filter { it.parentId == parentId }.flatMap { listOf(it to depth) + tree(it.id, depth + 1) }

    fun count(folderId: Long): Int {
        val inside = withDescendants(folderId)
        return places.values.count { it in inside }
    }
}

private data class Results(
    val documents: List<DocumentSummary>,
    val filter: Long?,
    val query: String,
    val scope: SearchScope,
)

private data class Pending(
    val found: Results,
    val categories: List<Category>,
    val selection: LongArray,
    val refusal: DocumentError?,
    val tags: TagFilter,
)

/** The search finds documents in every folder; otherwise the library shows one folder. */
private fun Pending.toState(place: FolderView): LibraryState {
    val isSearching = found.query.isNotBlank()
    val shown = found.documents.filter { tags.accepts(it.id) && (isSearching || place.isShowing(it.id)) }
    // A document deleted elsewhere, or that the search hides, leaves the selection.
    val present = if (selection.isEmpty()) emptySet() else shown.mapTo(HashSet()) { it.id }
    return LibraryState(
        documents = shown,
        categories = categories,
        filter = found.filter,
        query = found.query,
        selection = selection.filterTo(LinkedHashSet()) { it in present },
        refusal = refusal,
        scope = found.scope,
        tags = tags,
        folders = place.copy(unfiledCount = found.documents.count { it.id !in place.places }),
    )
}

/** Whether the library, in the folder it shows, lists this document. */
private fun FolderView.isShowing(documentId: Long): Boolean =
    when (current) {
        null -> false
        UNFILED -> documentId !in places
        else -> places[documentId] == current
    }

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
        search: SearchRepository,
        tags: TagRepository,
        folders: FolderRepository,
    ) : ViewModel() {
        private val selection: StateFlow<LongArray> = savedState.getStateFlow(SELECTION, longArrayOf())
        private val refusal = MutableStateFlow<DocumentError?>(null)

        /** What the user asked for, at once. [state] follows as soon as the results are there. */
        val query = LibraryQuery(savedState, onChange = ::clearSelection)

        private val results: Flow<Results> =
            combine(query.category, query.text, query.scope, ::Triple).flatMapLatest { (categoryId, text, where) ->
                search.search(text, categoryId, where).map { Results(it, categoryId, text, where) }
            }

        private val tagFilter: Flow<TagFilter> =
            combine(tags.observeAll(), tags.observeAssignments(), query.tags) { all, assignments, chosen ->
                // A tag deleted since then would hide every document.
                TagFilter(all, assignments, chosen.filterTo(HashSet()) { id -> all.any { it.id == id } })
            }

        private val folderView: Flow<FolderView> =
            combine(folders.observeAll(), folders.observePlaces(), query.folder) { all, places, current ->
                // A folder deleted meanwhile leaves the library at the top.
                val shown = current?.takeIf { it == UNFILED || all.any { folder -> folder.id == it } }
                FolderView(all, shown, places, unfiledCount = 0)
            }

        /** Null while loading. */
        val state: StateFlow<LibraryState?> =
            combine(
                results,
                categories.observeAll(),
                selection,
                refusal,
                tagFilter,
            ) { found, all, selected, error, tagged -> Pending(found, all, selected, error, tagged) }
                .combine(folderView, Pending::toState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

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

        /** Opens a folder; null goes back to the list of folders. */
        fun openFolder(folderId: Long?) = query.open(folderId)

        /** Goes to the folder above, or to the list of folders. */
        fun goUp() {
            val view = state.value?.folders ?: return
            query.open(view.currentFolder?.parentId)
        }

        fun dismissRefusal() {
            refusal.value = null
        }
    }
