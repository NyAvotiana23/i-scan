package com.iscan.feature.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ReadingSettings
import com.iscan.core.model.SettingsRepository
import com.iscan.core.model.StorageError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

internal const val STOP_DELAY_MS = 5_000L
private const val TAG = "Settings"

@HiltViewModel
internal class SettingsViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
    ) : ViewModel() {
        private val mutableFailure = MutableStateFlow<StorageError?>(null)

        /** The last change could not be saved. Nothing has changed. */
        val failure: StateFlow<StorageError?> = mutableFailure.asStateFlow()

        /** Null while loading. */
        val reading: StateFlow<ReadingSettings?> =
            settings.reading.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        fun setPhoneRegion(region: String) {
            save { settings.setPhoneRegion(region) }
        }

        fun setLabelLength(length: Int) {
            save { settings.setLabelLength(length) }
        }

        fun dismissFailure() {
            mutableFailure.value = null
        }

        private fun save(change: suspend () -> Unit) {
            viewModelScope.launch {
                try {
                    change()
                } catch (error: IOException) {
                    Log.w(TAG, "Settings not saved", error)
                    mutableFailure.value = StorageError.WRITE_FAILED
                }
            }
        }
    }
