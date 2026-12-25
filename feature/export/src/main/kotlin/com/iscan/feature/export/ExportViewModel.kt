package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportPreset
import com.iscan.core.model.ExportPresetRepository
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportSettingsRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.PresetError
import com.iscan.core.model.PromptRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val DOCUMENT_IDS = "documentIds"
private const val DRAFT = "draft"
internal const val STOP_DELAY_MS = 5_000L

internal sealed interface ExportDialog {
    /** Some documents have not been read yet: wait, or export them as they are. */
    data class Unread(
        val options: ExportOptions,
        val count: Int,
    ) : ExportDialog

    /** A preset that matches no document. */
    data object Empty : ExportDialog

    data class NamePreset(
        val error: PresetError? = null,
    ) : ExportDialog
}

/** Prepares an export. [ExportRunViewModel] follows it once started. */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class ExportViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val service: ExportService,
        private val presets: ExportPresetRepository,
        private val settings: ExportSettingsRepository,
        categories: CategoryRepository,
        prompts: PromptRepository,
    ) : ViewModel() {
        private val selection: Set<Long> = savedState.get<LongArray>(DOCUMENT_IDS).orEmpty().toSet()
        private val draft: StateFlow<ExportDraft> =
            savedState.getStateFlow(
                DRAFT,
                ExportDraft(kind = if (selection.isEmpty()) ScopeKind.ALL else ScopeKind.SELECTION),
            )

        private val choices =
            combine(
                categories.observeAll(),
                presets.presets,
                prompts.prompts,
                prompts.defaults,
                settings.settings,
            ) { all, presetList, promptList, defaults, current ->
                ExportChoices(all, presetList, promptList, defaults, current)
            }

        private val overview: Flow<ExportOverview?> =
            draft
                .map { it.scope(selection) to it.content }
                .distinctUntilChanged()
                .flatMapLatest { (scope, content) ->
                    // Never the numbers of the previous choice next to the new one.
                    service.observeOverview(scope, content).map<_, ExportOverview?> { it }.onStart { emit(null) }
                }

        /** Null while loading. */
        val state: StateFlow<ExportFormState?> =
            combine(draft, choices, overview) { currentDraft, currentChoices, currentOverview ->
                ExportFormState(currentDraft, selection, currentChoices, currentOverview)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        private val mutableDialog = MutableStateFlow<ExportDialog?>(null)
        val dialog = mutableDialog.asStateFlow()
        private var request: Job? = null
        private var savingPreset: Job? = null

        fun edit(change: (ExportDraft) -> ExportDraft) {
            savedState[DRAFT] = change(draft.value)
        }

        fun setDocumentsPerLot(count: Int) {
            viewModelScope.launch { settings.setDocumentsPerLot(count) }
        }

        fun export() {
            val form = state.value ?: return
            request(form.scope, form.draft.content) { overview -> form.copy(overview = overview).toOptions() }
        }

        fun launchPreset(preset: ExportPreset) {
            request(preset.options.scope, preset.options.content) { overview ->
                preset.toOptions(choices.first(), overview)
            }
        }

        /** Answers [ExportDialog.Unread]. */
        fun start(waitForOcr: Boolean) {
            val unread = mutableDialog.value as? ExportDialog.Unread ?: return
            mutableDialog.value = null
            viewModelScope.launch { service.start(unread.options, waitForOcr) }
        }

        fun askPresetName() {
            mutableDialog.value = ExportDialog.NamePreset()
        }

        fun savePreset(name: String) {
            val options = state.value?.presetOptions ?: return
            // A second tap would be told that the name it has just saved is taken.
            if (savingPreset?.isActive == true || mutableDialog.value !is ExportDialog.NamePreset) return
            savingPreset =
                viewModelScope.launch {
                    val outcome = presets.create(name, options)
                    mutableDialog.value = (outcome as? Outcome.Failure)?.let { ExportDialog.NamePreset(it.error) }
                }
        }

        fun dismissDialog() {
            mutableDialog.value = null
        }

        /** Counts again at the last moment: documents may have been added or read since the screen was opened. */
        private fun request(
            scope: ExportScope,
            content: ExportContent,
            options: suspend (ExportOverview) -> ExportOptions,
        ) {
            if (request?.isActive == true) return
            request =
                viewModelScope.launch {
                    val overview = service.observeOverview(scope, content).first()
                    when {
                        overview.documentCount == 0 -> {
                            mutableDialog.value = ExportDialog.Empty
                        }

                        overview.unreadCount > 0 -> {
                            mutableDialog.value = ExportDialog.Unread(options(overview), overview.unreadCount)
                        }

                        else -> {
                            service.start(options(overview), waitForOcr = false)
                        }
                    }
                }
        }
    }

private fun LongArray?.orEmpty(): LongArray = this ?: longArrayOf()
