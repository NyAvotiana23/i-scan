package com.iscan.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.DocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** « Sauvegarde et restauration ». */
@HiltViewModel
internal class BackupViewModel
    @Inject
    constructor(
        private val backups: BackupService,
        documents: DocumentRepository,
    ) : ViewModel() {
        val state: StateFlow<BackupState> = backups.state

        /** Documents that a restoration would replace. Null until they are counted. */
        val documentCount: StateFlow<Int?> =
            documents
                .observeSummaries()
                .map { it.size }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        private val mutableIsRestoring = MutableStateFlow(false)

        /** The application is about to restart: a second tap must do nothing. */
        val isRestoring: StateFlow<Boolean> = mutableIsRestoring.asStateFlow()

        fun save(uri: String) = run { backups.save(uri) }

        fun check(uri: String) = run { backups.check(uri) }

        fun cancel() = run { backups.cancel() }

        fun dismiss() = run { backups.dismiss() }

        fun restore() {
            if (mutableIsRestoring.compareAndSet(expect = false, update = true)) run { backups.restore() }
        }

        private fun run(action: suspend () -> Unit) {
            viewModelScope.launch { action() }
        }
    }
