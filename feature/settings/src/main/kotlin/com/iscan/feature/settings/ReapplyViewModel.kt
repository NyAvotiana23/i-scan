package com.iscan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.ReapplyProgress
import com.iscan.core.model.StorageError
import com.iscan.core.model.errorOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal sealed interface ReapplyState {
    data object Idle : ReapplyState

    data class Running(
        val progress: ReapplyProgress,
    ) : ReapplyState

    /** Finished while the screen was open. */
    data object Done : ReapplyState
}

/** « Appliquer aux documents existants ». */
@HiltViewModel
internal class ReapplyViewModel
    @Inject
    constructor(
        private val fields: FieldRepository,
    ) : ViewModel() {
        private val mutableFailure = MutableStateFlow<StorageError?>(null)

        /** The last change could not be saved. Nothing has changed. */
        val failure: StateFlow<StorageError?> = mutableFailure.asStateFlow()

        val state: StateFlow<ReapplyState> =
            fields
                .observeReapply()
                .scan<_, ReapplyState>(ReapplyState.Idle) { previous, progress ->
                    when {
                        progress != null -> ReapplyState.Running(progress)
                        previous is ReapplyState.Running -> ReapplyState.Done
                        else -> previous
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), ReapplyState.Idle)

        fun dismissFailure() {
            mutableFailure.value = null
        }

        fun start() {
            viewModelScope.launch { mutableFailure.value = fields.reapplyToDocuments().errorOrNull() }
        }
    }
