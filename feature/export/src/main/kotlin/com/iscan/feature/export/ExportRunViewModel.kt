package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.Outcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val IS_DELIVERED = "delivered"

internal sealed interface SaveState {
    data object None : SaveState

    data object Saving : SaveState

    data object Saved : SaveState

    data class Failed(
        val error: ExportError,
    ) : SaveState
}

/** Follows the running export, then hands over its files. */
@HiltViewModel
internal class ExportRunViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val service: ExportService,
    ) : ViewModel() {
        val state: StateFlow<ExportState> = service.state

        private val mutableSaving = MutableStateFlow<SaveState>(SaveState.None)
        val saving = mutableSaving.asStateFlow()

        /** The files were saved or shared: leaving loses nothing. */
        val isDelivered: StateFlow<Boolean> = savedState.getStateFlow(IS_DELIVERED, false)

        fun cancel() {
            viewModelScope.launch { service.cancel() }
        }

        fun save(destination: ExportDestination) {
            if (mutableSaving.value == SaveState.Saving) return
            mutableSaving.value = SaveState.Saving
            viewModelScope.launch {
                when (val outcome = service.save(destination)) {
                    is Outcome.Success -> {
                        mutableSaving.value = SaveState.Saved
                        savedState[IS_DELIVERED] = true
                    }

                    is Outcome.Failure -> {
                        mutableSaving.value = SaveState.Failed(outcome.error)
                    }
                }
            }
        }

        fun markShared() {
            savedState[IS_DELIVERED] = true
            viewModelScope.launch { service.markShared() }
        }

        /** Closes the result or the failure. */
        fun dismiss() {
            mutableSaving.value = SaveState.None
            savedState[IS_DELIVERED] = false
            viewModelScope.launch { service.dismiss() }
        }
    }
