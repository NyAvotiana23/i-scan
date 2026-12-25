package com.iscan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.StorageMonitor
import com.iscan.core.model.StorageUsage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
internal class StorageUsageViewModel
    @Inject
    constructor(
        private val storage: StorageMonitor,
    ) : ViewModel() {
        /** Measured again each time the screen comes back. Null during the first measure. */
        val usage: StateFlow<StorageUsage?> =
            flow { emit(storage.usage()) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)
    }
