package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.Outcome
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val OPENED_AT = "openedAt"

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
        savedState: SavedStateHandle,
        private val service: ExportService,
    ) : ViewModel() {
        val state: StateFlow<ExportState> = service.state

        private val mutableSaving = MutableStateFlow<SaveState>(SaveState.None)
        val saving = mutableSaving.asStateFlow()

        // Kept with the screen, which Android may close and open again during the export.
        private val openedAt: Long =
            savedState[OPENED_AT] ?: System.currentTimeMillis().also { savedState[OPENED_AT] = it }

        /** The export was asked for before this screen was opened: the user came to prepare another one. */
        fun isEarlier(result: ExportResult): Boolean = result.exportedAt.toInstant().toEpochMilli() < openedAt

        fun cancel() {
            viewModelScope.launch { service.cancel() }
        }

        fun save(destination: ExportDestination) {
            if (mutableSaving.value == SaveState.Saving) return
            mutableSaving.value = SaveState.Saving
            viewModelScope.launch {
                mutableSaving.value =
                    when (val outcome = service.save(destination)) {
                        is Outcome.Success -> SaveState.Saved
                        is Outcome.Failure -> SaveState.Failed(outcome.error)
                    }
            }
        }

        /** Closes the result or the failure. */
        fun dismiss() {
            mutableSaving.value = SaveState.None
            viewModelScope.launch { service.dismiss() }
        }
    }
