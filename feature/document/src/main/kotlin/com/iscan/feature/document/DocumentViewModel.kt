package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import android.net.Uri
import com.iscan.core.model.RelativeBox
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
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
        /** Images of the gallery are being copied. */
        val isAddingFaces: Boolean = false,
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
        private val isAddingFaces = MutableStateFlow(false)

        val state: StateFlow<DocumentState> =
            combine(
                documents.observe(documentId),
                categories.observeAll(),
                refusal,
                isAddingFaces,
            ) { document, all, error, isAdding ->
                if (document == null) {
                    if (isDeleting) DocumentState.Deleted else DocumentState.Missing
                } else {
                    DocumentState.Content(document, all.filterNot { it.id == document.category.id }, error, isAdding)
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), DocumentState.Loading)

        fun reorder(partIds: List<Long>) = change { documents.reorderParts(documentId, partIds) }

        /** Adds one face per image of the gallery. */
        fun addFaces(images: List<ImageUri>) {
            isAddingFaces.value = true
            viewModelScope.launch {
                when (val outcome = documents.addParts(documentId, images, DocumentSource.IMPORT)) {
                    is Outcome.Failure -> {
                        refusal.value = outcome.error
                    }

                    // The others are there: the message is about those that are not.
                    is Outcome.Success -> {
                        if (outcome.value.missingImages.isNotEmpty()) {
                            refusal.value = DocumentError.Storage(StorageError.UNREADABLE_IMAGE)
                        }
                    }
                }
                isAddingFaces.value = false
            }
        }

        /** Replaces the face or page with the kept part of its image; the text is then read again. */
        fun crop(
            partId: Long,
            image: File,
            box: RelativeBox,
            cacheDir: File,
        ) {
            viewModelScope.launch {
                val cropped = File(cacheDir, "crops/${image.nameWithoutExtension}.jpg")
                if (!withContext(Dispatchers.IO) { crop(image, box, cropped) }) {
                    refusal.value = DocumentError.Storage(StorageError.UNREADABLE_IMAGE)
                    return@launch
                }
                val outcome = documents.replacePart(partId, ImageUri(Uri.fromFile(cropped).toString()))
                withContext(Dispatchers.IO) { cropped.delete() }
                if (outcome is Outcome.Failure) refusal.value = outcome.error
            }
        }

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
