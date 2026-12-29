package com.iscan.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.BatchId
import com.iscan.core.model.ScanRecovery
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

/** Scans whose saving was interrupted, shown at the top of the library until the user has dealt with them. */
@HiltViewModel
internal class InterruptedViewModel
    @Inject
    constructor(
        private val recovery: ScanRecovery,
    ) : ViewModel() {
        val interrupted: StateFlow<InterruptedScans> =
            combine(recovery.pending, recovery.recovered) { pending, recovered ->
                InterruptedScans(pending, recovered.size)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), InterruptedScans())

        fun retry(batchId: BatchId) {
            viewModelScope.launch { recovery.retry(batchId) }
        }

        fun discard(batchId: BatchId) {
            viewModelScope.launch { recovery.discard(batchId) }
        }

        fun dismissRecovered() {
            viewModelScope.launch { recovery.dismissRecovered() }
        }
    }
