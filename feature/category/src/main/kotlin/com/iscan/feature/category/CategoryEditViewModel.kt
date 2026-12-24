package com.iscan.feature.category

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryError
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.Outcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val CATEGORY_ID = "categoryId"
private const val FORM = "form"

internal data class CategoryEditState(
    val isLoading: Boolean,
    val form: CategoryForm = CategoryForm(),
    /** Before any change. */
    val initial: CategoryForm = CategoryForm(),
    /** The category being modified, or null for a new one. */
    val category: Category? = null,
    val error: CategoryError? = null,
    /** Documents that prevent the deletion, when [error] is `NotEmpty`. */
    val blockingDocuments: List<String> = emptyList(),
    /** Saved or deleted: the screen must close. */
    val isDone: Boolean = false,
) {
    val isFrozen: Boolean
        get() = category?.isIdentityFrozen == true
}

@HiltViewModel
internal class CategoryEditViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val categories: CategoryRepository,
        private val documents: DocumentRepository,
    ) : ViewModel() {
        private val categoryId: Long? = savedState[CATEGORY_ID]
        private val mutableState = MutableStateFlow(CategoryEditState(isLoading = categoryId != null))
        val state: StateFlow<CategoryEditState> = mutableState.asStateFlow()
        private var suggestion: Job? = null
        private var saving: Job? = null

        init {
            val typed: CategoryForm? = savedState[FORM]
            if (categoryId == null) {
                mutableState.update { it.copy(form = typed ?: CategoryForm()) }
            } else {
                viewModelScope.launch { load(categoryId, typed) }
            }
        }

        /** Changes any value except the name and the identifiers. */
        fun edit(change: (CategoryForm) -> CategoryForm) {
            mutableState.update { it.copy(form = change(it.form), error = null) }
            savedState[FORM] = state.value.form
        }

        fun rename(name: String) {
            edit { it.copy(name = name) }
            if (state.value.form.hasOwnIdentifiers) return
            suggestion?.cancel()
            suggestion =
                viewModelScope.launch {
                    val identifiers = categories.suggestIdentifiers(name)
                    edit { it.withIdentifiers(identifiers) }
                }
        }

        fun save() {
            if (saving?.isActive == true) return
            saving =
                viewModelScope.launch {
                    suggestion?.join()
                    val form = state.value.form
                    val outcome =
                        if (categoryId == null) {
                            categories.create(form.toSettings())
                        } else {
                            categories.update(categoryId, form.toSettings()).withValue(categoryId)
                        }
                    when (outcome) {
                        is Outcome.Failure -> refuse(outcome.error)
                        is Outcome.Success -> finish(categories.setHidden(outcome.value, isHidden = !form.isVisible))
                    }
                }
        }

        fun delete() {
            val id = categoryId ?: return
            viewModelScope.launch { finish(categories.delete(id)) }
        }

        fun dismissError() {
            mutableState.update { it.copy(error = null) }
        }

        private suspend fun load(
            id: Long,
            typed: CategoryForm?,
        ) {
            val category = categories.observe(id).first()
            mutableState.value =
                if (category == null) {
                    CategoryEditState(isLoading = false, error = CategoryError.NotFound)
                } else {
                    val saved = CategoryForm.of(category)
                    CategoryEditState(isLoading = false, form = typed ?: saved, initial = saved, category = category)
                }
        }

        private suspend fun finish(outcome: Outcome<Unit, CategoryError>) {
            when (outcome) {
                is Outcome.Success -> mutableState.update { it.copy(isDone = true) }
                is Outcome.Failure -> refuse(outcome.error)
            }
        }

        private suspend fun refuse(error: CategoryError) {
            val blocking =
                if (error is CategoryError.NotEmpty) {
                    documents.observeSummaries(categoryId).first().map { it.code }
                } else {
                    emptyList()
                }
            mutableState.update { it.copy(error = error, blockingDocuments = blocking) }
        }
    }

private fun Outcome<Unit, CategoryError>.withValue(value: Long): Outcome<Long, CategoryError> =
    when (this) {
        is Outcome.Success -> Outcome.Success(value)
        is Outcome.Failure -> this
    }
