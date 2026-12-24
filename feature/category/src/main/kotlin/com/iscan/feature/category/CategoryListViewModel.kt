package com.iscan.feature.category

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

@HiltViewModel
internal class CategoryListViewModel
    @Inject
    constructor(
        private val repository: CategoryRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val categories: StateFlow<List<Category>?> =
            repository
                .observeAll()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        fun reorder(ids: List<Long>) {
            viewModelScope.launch { repository.reorder(ids) }
        }
    }
