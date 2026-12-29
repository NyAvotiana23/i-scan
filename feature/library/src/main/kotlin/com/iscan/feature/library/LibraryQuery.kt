package com.iscan.feature.library

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.SearchScope
import kotlinx.coroutines.flow.StateFlow

private const val FILTER = "filter"
private const val QUERY = "query"
private const val SCOPE = "scope"
private const val TAG_FILTER = "tags"
private const val FOLDER = "folder"

/** Stands for the documents that are in no folder. */
internal const val UNFILED = -1L

/** Search and filters of the library, kept when Android closes the application. */
internal class LibraryQuery(
    private val savedState: SavedStateHandle,
    /** Called before any change. */
    private val onChange: () -> Unit,
) {
    val category: StateFlow<Long?> = savedState.getStateFlow(FILTER, null)
    val text: StateFlow<String> = savedState.getStateFlow(QUERY, "")
    val scope: StateFlow<SearchScope> = savedState.getStateFlow(SCOPE, SearchScope.EVERYTHING)
    val tags: StateFlow<LongArray> = savedState.getStateFlow(TAG_FILTER, longArrayOf())

    /** Null for the list of folders, [UNFILED] for the documents in none. */
    val folder: StateFlow<Long?> = savedState.getStateFlow(FOLDER, null)

    fun open(folderId: Long?) = save(FOLDER, folderId)

    fun search(text: String) = save(QUERY, text)

    fun searchIn(scope: SearchScope) = save(SCOPE, scope)

    fun filterBy(categoryId: Long?) = save(FILTER, categoryId)

    /** Shows only the documents that have this tag too, or stops doing so. */
    fun toggleTag(tagId: Long) {
        val current = tags.value.toSet()
        save(TAG_FILTER, (if (tagId in current) current - tagId else current + tagId).toLongArray())
    }

    /** Leaves every filter. The search stays. */
    fun showAll() {
        filterBy(null)
        save(TAG_FILTER, longArrayOf())
    }

    private fun save(
        key: String,
        value: Any?,
    ) {
        onChange()
        savedState[key] = value
    }
}
