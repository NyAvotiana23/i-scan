package com.iscan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CustomField
import com.iscan.core.model.FieldRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
internal class FieldListViewModel
    @Inject
    constructor(
        repository: FieldRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val fields: StateFlow<List<CustomField>?> =
            repository
                .observeCustomFields()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)
    }
