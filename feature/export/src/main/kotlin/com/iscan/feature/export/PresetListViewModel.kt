package com.iscan.feature.export

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ExportPreset
import com.iscan.core.model.ExportPresetRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.PresetError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class PresetListState(
    val presets: List<ExportPreset>,
    val categories: List<Category>,
)

internal sealed interface PresetDialog {
    data class Rename(
        val preset: ExportPreset,
        val error: PresetError? = null,
    ) : PresetDialog

    data class Delete(
        val preset: ExportPreset,
        val error: PresetError? = null,
    ) : PresetDialog
}

@HiltViewModel
internal class PresetListViewModel
    @Inject
    constructor(
        private val repository: ExportPresetRepository,
        categories: CategoryRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val state: StateFlow<PresetListState?> =
            combine(repository.presets, categories.observeAll(), ::PresetListState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        private val mutableDialog = MutableStateFlow<PresetDialog?>(null)
        val dialog = mutableDialog.asStateFlow()

        fun open(dialog: PresetDialog) {
            mutableDialog.value = dialog
        }

        fun dismiss() {
            mutableDialog.value = null
        }

        fun rename(
            preset: ExportPreset,
            name: String,
        ) {
            viewModelScope.launch {
                val outcome = repository.rename(preset.id, name)
                mutableDialog.value = (outcome as? Outcome.Failure)?.let { PresetDialog.Rename(preset, it.error) }
            }
        }

        fun delete(preset: ExportPreset) {
            viewModelScope.launch {
                val outcome = repository.delete(preset.id)
                mutableDialog.value = (outcome as? Outcome.Failure)?.let { PresetDialog.Delete(preset, it.error) }
            }
        }
    }
