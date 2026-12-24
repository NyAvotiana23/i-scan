package com.iscan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ReadingSettings
import com.iscan.core.model.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal const val STOP_DELAY_MS = 5_000L

@HiltViewModel
internal class SettingsViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
    ) : ViewModel() {
        /** Null while loading. */
        val reading: StateFlow<ReadingSettings?> =
            settings.reading.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        fun setPhoneRegion(region: String) {
            viewModelScope.launch { settings.setPhoneRegion(region) }
        }

        fun setLabelLength(length: Int) {
            viewModelScope.launch { settings.setLabelLength(length) }
        }
    }
