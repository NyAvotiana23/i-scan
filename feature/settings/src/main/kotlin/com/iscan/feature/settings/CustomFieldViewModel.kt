package com.iscan.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.errorOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val FORM = "form"
private const val PREVIEW_DOCUMENT = "previewDocument"

// A fast typist does not need a result for each letter.
private const val TYPING_PAUSE_MS = 150L

internal data class CustomFieldState(
    val isLoading: Boolean = false,
    val form: CustomFieldForm = CustomFieldForm(),
    /** Before any change. */
    val initial: CustomFieldForm = CustomFieldForm(),
    val error: CustomFieldError? = null,
    val step: Step = Step.EDITING,
) {
    /** [SAVED] offers to apply the field to the existing documents, [CLOSED] leaves the screen. */
    enum class Step { EDITING, SAVED, CLOSED }
}

/** What the rule being typed finds in a document. */
internal data class FieldPreview(
    val document: DocumentSummary,
    val values: List<String>,
    val error: CustomFieldError?,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class CustomFieldViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val fields: FieldRepository,
        private val documentRepository: DocumentRepository,
    ) : ViewModel() {
        private val fieldId: Long? = savedState[FIELD_ID]
        val isNew: Boolean = fieldId == null
        private val mutableState = MutableStateFlow(CustomFieldState(isLoading = !isNew))
        val state: StateFlow<CustomFieldState> = mutableState.asStateFlow()
        private var saving: Job? = null

        /** Documents on which the rule can be tried, newest first. */
        val documents: StateFlow<List<DocumentSummary>> =
            documentRepository
                .observeSummaries()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), emptyList())

        /** Null when there is no document to try the rule on. */
        val preview: StateFlow<FieldPreview?> =
            combine(
                documents,
                savedState.getStateFlow<Long?>(PREVIEW_DOCUMENT, null),
                state.map { it.form.definition }.distinctUntilChanged(),
            ) { all, chosenId, definition ->
                (all.firstOrNull { it.id == chosenId } ?: all.firstOrNull()) to definition
            }.mapLatest { (document, definition) ->
                if (document == null) return@mapLatest null
                delay(TYPING_PAUSE_MS)
                when (val outcome = fields.preview(document.id, definition)) {
                    is Outcome.Success -> FieldPreview(document, outcome.value, error = null)
                    is Outcome.Failure -> FieldPreview(document, emptyList(), outcome.error)
                }
                // A personal expression can take long on a long text.
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        init {
            val typed: CustomFieldForm? = savedState[FORM]
            if (fieldId == null) {
                mutableState.update { it.copy(form = typed ?: CustomFieldForm()) }
            } else {
                viewModelScope.launch { load(fieldId, typed) }
            }
        }

        fun edit(form: CustomFieldForm) {
            savedState[FORM] = form
            mutableState.update { it.copy(form = form, error = null) }
        }

        fun tryOn(documentId: Long) {
            savedState[PREVIEW_DOCUMENT] = documentId
        }

        fun save() {
            if (saving?.isActive == true) return
            saving =
                viewModelScope.launch {
                    val form = state.value.form
                    val outcome =
                        if (fieldId == null) {
                            fields.create(form.name, form.definition)
                        } else {
                            fields.update(fieldId, form.name, form.definition)
                        }
                    val error = outcome.errorOrNull()
                    val hasDocuments = documentRepository.observeSummaries().first().isNotEmpty()
                    mutableState.update {
                        when {
                            error != null -> it.copy(error = error)
                            hasDocuments -> it.copy(step = CustomFieldState.Step.SAVED)
                            else -> it.copy(step = CustomFieldState.Step.CLOSED)
                        }
                    }
                }
        }

        /** Answers the question asked after saving. */
        fun finish(applyToDocuments: Boolean) {
            viewModelScope.launch {
                closeUnless(if (applyToDocuments) fields.reapplyToDocuments() else Outcome.Success(Unit))
            }
        }

        fun delete() {
            val id = fieldId ?: return
            viewModelScope.launch {
                closeUnless(fields.delete(id))
            }
        }

        fun dismissError() = mutableState.update { it.copy(error = null) }

        private fun closeUnless(outcome: Outcome<Unit, StorageError>) {
            val error = outcome.errorOrNull()?.let(CustomFieldError::Storage)
            mutableState.update {
                if (error == null) it.copy(step = CustomFieldState.Step.CLOSED) else it.copy(error = error)
            }
        }

        private suspend fun load(
            id: Long,
            typed: CustomFieldForm?,
        ) {
            val field = fields.observeCustomFields().first().firstOrNull { it.id == id }
            mutableState.value =
                when {
                    field == null -> CustomFieldState(error = CustomFieldError.NotFound)
                    else -> CustomFieldForm.of(field).let { CustomFieldState(form = typed ?: it, initial = it) }
                }
        }
    }
