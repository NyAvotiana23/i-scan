package com.iscan.core.ui

import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Outcome
import com.iscan.core.model.Tag
import com.iscan.core.model.TagError
import com.iscan.core.model.TagRepository
import com.iscan.core.model.errorOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

data class TagState(
    val tags: List<Tag>,
    /** Tags of each document. */
    val assignments: Map<Long, Set<Long>>,
) {
    fun tagsOf(documentId: Long): List<Tag> = tags.filter { it.id in assignments[documentId].orEmpty() }

    fun countOf(tagId: Long): Int = assignments.values.count { tagId in it }

    /** Whether all, some or none of the documents have the tag. */
    fun stateOf(
        documentIds: Set<Long>,
        tagId: Long,
    ): ToggleableState =
        when (documentIds.count { tagId in assignments[it].orEmpty() }) {
            0 -> ToggleableState.Off
            documentIds.size -> ToggleableState.On
            else -> ToggleableState.Indeterminate
        }

    /** Most used tags of the other documents, then those of [documentId]: a tap does not change their order. */
    fun suggestionsFor(
        documentId: Long,
        limit: Int,
    ): List<Tag> {
        val others = assignments.filterKeys { it != documentId }.values
        val frequent = tags.sortedByDescending { tag -> others.count { tag.id in it } }.take(limit)
        return (frequent + tagsOf(documentId)).distinct()
    }
}

/** Tags of any document. Every change is saved at once. */
@HiltViewModel
class TagViewModel
    @Inject
    constructor(
        private val repository: TagRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val state: StateFlow<TagState?> =
            combine(repository.observeAll(), repository.observeAssignments(), ::TagState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        private val mutableError = MutableStateFlow<TagError?>(null)
        val error: StateFlow<TagError?> = mutableError.asStateFlow()

        /** A tag that only some of the documents have is given to the others. */
        fun toggle(
            documentIds: Set<Long>,
            tagId: Long,
        ) {
            val isAssigned = state.value?.stateOf(documentIds, tagId) != ToggleableState.On
            change { repository.assign(documentIds, tagId, isAssigned) }
        }

        /** Creates a tag and gives it at once to [documentIds]. */
        fun create(
            name: String,
            parentId: Long?,
            documentIds: Set<Long> = emptySet(),
        ) = change {
            when (val created = repository.create(name, parentId)) {
                is Outcome.Failure -> created
                is Outcome.Success -> repository.assign(documentIds, created.value, isAssigned = true)
            }
        }

        fun update(tag: Tag) = change { repository.update(tag) }

        fun delete(id: Long) = change { repository.delete(id) }

        fun dismissError() {
            mutableError.value = null
        }

        private fun change(action: suspend () -> Outcome<Unit, TagError>) {
            viewModelScope.launch { action().errorOrNull()?.let { mutableError.value = it } }
        }
    }
