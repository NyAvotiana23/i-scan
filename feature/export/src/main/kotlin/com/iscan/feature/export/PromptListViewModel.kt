package com.iscan.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptDefaults
import com.iscan.core.model.PromptError
import com.iscan.core.model.PromptRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class PromptListState(
    val prompts: List<Prompt>,
    val defaults: PromptDefaults,
    val categories: List<Category>,
) {
    /** Prompt chosen for a category, or null when it follows the general one. */
    fun promptOf(category: Category): Prompt? =
        defaults.byCategory[category.id]?.let { id -> prompts.find { it.id == id } }
}

@HiltViewModel
internal class PromptListViewModel
    @Inject
    constructor(
        private val repository: PromptRepository,
        categories: CategoryRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val state: StateFlow<PromptListState?> =
            combine(repository.prompts, repository.defaults, categories.observeAll(), ::PromptListState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        private val mutableError = MutableStateFlow<PromptError?>(null)
        val error = mutableError.asStateFlow()

        fun setGeneral(prompt: Prompt) = change { repository.setGeneral(prompt.id) }

        fun setForCategory(
            category: Category,
            promptId: Long?,
        ) = change { repository.setForCategory(category.id, promptId) }

        fun delete(prompt: Prompt) = change { repository.delete(prompt.id) }

        fun dismissError() {
            mutableError.value = null
        }

        private fun change(action: suspend () -> Outcome<Unit, PromptError>) {
            viewModelScope.launch {
                val outcome = action()
                if (outcome is Outcome.Failure) mutableError.value = outcome.error
            }
        }
    }
