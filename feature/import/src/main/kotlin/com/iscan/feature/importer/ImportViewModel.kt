package com.iscan.feature.importer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.importer.FailedFile
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.ImportFile
import com.iscan.core.importer.ImportFileReader
import com.iscan.core.importer.ImportPreview
import com.iscan.core.importer.ImportRun
import com.iscan.core.importer.ImportService
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportState
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Names the file of the draft: the saved state itself must stay small. */
internal const val DRAFT_KEY = "draft"

/** Long enough not to save each step of a quick series of changes. */
internal const val SAVE_DELAY_MS = 300L
private const val STOP_DELAY_MS = 5_000L

private enum class Phase { LOADING, OPEN, CLOSED }

/** Why a request about the import itself was refused. */
internal sealed interface ImportRefusal {
    data class Storage(
        val error: StorageError,
    ) : ImportRefusal

    /** Another import is in progress, or its report has not been read. */
    data object OtherImport : ImportRefusal
}

@HiltViewModel
internal class ImportViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val drafts: DraftStore,
        private val reader: ImportFileReader,
        private val service: ImportService,
        categories: CategoryRepository,
    ) : ViewModel() {
        private val draftId = savedState[DRAFT_KEY] ?: UUID.randomUUID().toString().also { savedState[DRAFT_KEY] = it }
        private val draft = MutableStateFlow(ImportDraft())
        private val readCount = MutableStateFlow(0)
        private val phase = MutableStateFlow(Phase.LOADING)

        /** Stays until the screen clears it. */
        val refusal = MutableStateFlow<ImportRefusal?>(null)
        private var reading: Job? = null
        private var starting: Job? = null

        val state: StateFlow<ImportUiState> =
            combine(draft, readCount, categories.observeForScan(), service.current, phase, ::stateOf)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), ImportUiState.Loading)

        init {
            addCloseable { drafts.delete(draftId) }
            viewModelScope.launch {
                drafts.deleteOthers(draftId)
                val saved = drafts.load(draftId)
                // The picker may have answered first: its files replace the draft.
                if (saved != null && draft.compareAndSet(ImportDraft(), saved)) onFilesChosen(saved.pendingUris)
                phase.value = Phase.OPEN
                draft.collectLatest {
                    delay(SAVE_DELAY_MS)
                    drafts.save(draftId, it)
                }
            }
        }

        /** [uris] is empty when the user leaves the picker without choosing. */
        fun onFilesChosen(uris: List<String>) {
            if (uris.isEmpty()) return
            draft.value = ImportDraft(pendingUris = uris.distinct())
            readCount.value = 0
            reading?.cancel()
            reading =
                viewModelScope.launch {
                    val files = mutableListOf<ImportFile>()
                    val failed = mutableListOf<FailedFile>()
                    reader.read(draft.value.pendingUris.map(::ImageUri)).collect { result ->
                        when (result) {
                            is Outcome.Success -> files += result.value
                            is Outcome.Failure -> failed += result.error
                        }
                        readCount.update { it + 1 }
                    }
                    val known = service.knownFingerprints()
                    draft.update { it.withFiles(files, failed, known) }
                }
        }

        fun chooseCategory(category: Category) = draft.update { it.withCategory(category) }

        fun group(
            grouping: Grouping,
            pdfPagesPerDocument: Int?,
        ) = change { draft, category -> draft.withGrouping(grouping, category.settings, pdfPagesPerDocument) }

        fun edit(change: (ImportPreview) -> ImportPreview) = draft.update { it.edited(change) }

        fun restore(file: ImportFile) = change { draft, category -> draft.restored(file, category.settings) }

        fun start() {
            if (starting?.isActive == true) return
            starting =
                viewModelScope.launch {
                    val plan = draft.value.toPlan(UUID.randomUUID().toString()) ?: return@launch
                    // After a refusal, the preview stays: the user can make room, or wait, and try again.
                    when (val started = service.start(plan)) {
                        is Outcome.Failure -> {
                            refusal.value = ImportRefusal.Storage(started.error)
                        }

                        is Outcome.Success -> {
                            if (started.value) {
                                draft.value = ImportDraft()
                            } else {
                                refusal.value =
                                    ImportRefusal.OtherImport
                            }
                        }
                    }
                }
        }

        /** Stops the import, or goes on with a suspended one. */
        fun control(request: suspend ImportService.() -> Outcome<Unit, StorageError>) {
            viewModelScope.launch { refusal.value = service.request().refusal() }
        }

        /** Forgets the report. A draft refused because of this import can then be started. */
        fun finish() {
            viewModelScope.launch {
                refusal.value = service.dismiss().refusal()
                if (refusal.value == null && draft.value.files.isEmpty()) phase.value = Phase.CLOSED
            }
        }

        /** Goes one step back. An import in progress goes on without its screen. */
        fun back() {
            when (state.value) {
                is ImportUiState.Finished -> {
                    finish()
                }

                is ImportUiState.Previewing -> {
                    draft.update { it.copy(isChoosingCategory = true) }
                }

                is ImportUiState.Reading, is ImportUiState.NothingReadable, is ImportUiState.ChoosingCategory -> {
                    reading?.cancel()
                    draft.value = ImportDraft()
                }

                else -> {
                    phase.value = Phase.CLOSED
                }
            }
        }

        private fun change(transform: (ImportDraft, Category) -> ImportDraft) {
            val category = (state.value as? ImportUiState.Previewing)?.category ?: return
            draft.update { transform(it, category) }
        }
    }

private fun Outcome<Unit, StorageError>.refusal(): ImportRefusal? =
    (this as? Outcome.Failure)?.let { ImportRefusal.Storage(it.error) }

private fun stateOf(
    draft: ImportDraft,
    readCount: Int,
    categories: List<Category>,
    run: ImportRun?,
    phase: Phase,
): ImportUiState =
    when {
        phase == Phase.LOADING -> ImportUiState.Loading
        phase == Phase.CLOSED -> ImportUiState.Closed
        run != null -> stateOf(run)
        else -> stateOf(draft, readCount, categories)
    }

private fun stateOf(run: ImportRun): ImportUiState =
    when (run.state) {
        ImportState.RUNNING -> ImportUiState.Running(run)
        ImportState.SUSPENDED -> ImportUiState.Suspended(run)
        ImportState.DONE, ImportState.CANCELLED -> ImportUiState.Finished(run)
    }

private fun stateOf(
    draft: ImportDraft,
    readCount: Int,
    categories: List<Category>,
): ImportUiState {
    val category = categories.find { it.id == draft.categoryId }
    val editedId = draft.categoryId.takeIf { draft.isEdited }
    return when {
        draft.pendingUris.isNotEmpty() -> ImportUiState.Reading(readCount, draft.pendingUris.size)
        draft.files.isEmpty() && draft.failedFiles.isEmpty() -> ImportUiState.ChoosingFiles
        draft.files.isEmpty() -> ImportUiState.NothingReadable(draft.failedFiles)
        category == null || draft.isChoosingCategory -> ImportUiState.ChoosingCategory(categories, editedId)
        else -> ImportUiState.Previewing(draft, category, draft.groupingError(category.settings))
    }
}
