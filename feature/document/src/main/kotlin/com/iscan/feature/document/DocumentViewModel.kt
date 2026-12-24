package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.Outcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal const val DOCUMENT_ID = "documentId"
private const val STOP_DELAY_MS = 5_000L

internal sealed interface DocumentState {
    data object Loading : DocumentState

    data object Missing : DocumentState

    /** Deleted from this screen, which must close. */
    data object Deleted : DocumentState

    data class Content(
        val document: Document,
        /** Categories this document can move to. */
        val moveTargets: List<Category>,
        val refusal: DocumentError?,
    ) : DocumentState
}

@HiltViewModel
internal class DocumentViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val documents: DocumentRepository,
        categories: CategoryRepository,
    ) : ViewModel() {
        private val documentId: Long = checkNotNull(savedState[DOCUMENT_ID])
        private var isDeleting = false
        private val refusal = MutableStateFlow<DocumentError?>(null)

        val state: StateFlow<DocumentState> =
            combine(documents.observe(documentId), categories.observeAll(), refusal) { document, all, error ->
                if (document == null) {
                    if (isDeleting) DocumentState.Deleted else DocumentState.Missing
                } else {
                    DocumentState.Content(document, all.filterNot { it.id == document.category.id }, error)
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), DocumentState.Loading)

        fun reorder(partIds: List<Long>) = change { documents.reorderParts(documentId, partIds) }

        fun deletePart(partId: Long) = change { documents.deletePart(partId) }

        fun moveTo(categoryId: Long) = change { documents.changeCategory(setOf(documentId), categoryId) }

        fun delete() {
            isDeleting = true
            viewModelScope.launch {
                val outcome = documents.delete(setOf(documentId))
                if (outcome is Outcome.Failure) {
                    isDeleting = false
                    refusal.value = outcome.error
                }
            }
        }

        fun dismissRefusal() {
            refusal.value = null
        }

        private fun change(action: suspend () -> Outcome<Unit, DocumentError>) {
            viewModelScope.launch {
                val outcome = action()
                if (outcome is Outcome.Failure) refusal.value = outcome.error
            }
        }
    }
