package com.iscan.feature.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

@HiltViewModel
internal class CategoryPanelViewModel
    @Inject
    constructor(
        categories: CategoryRepository,
        private val options: CaptureOptions,
    ) : ViewModel() {
        val isPhoto = MutableStateFlow(options.isPhoto)

        fun setPhoto(isOn: Boolean) {
            options.isPhoto = isOn
            isPhoto.value = isOn
        }

        /** Null while loading. */
        val categories: StateFlow<List<Category>?> =
            categories
                .observeForScan()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)
    }
