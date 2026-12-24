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

internal const val DRAFT_KEY = "draft"

/** Long enough not to save each step of a quick series of changes. */
internal const val SAVE_DELAY_MS = 300L
private const val STOP_DELAY_MS = 5_000L

@HiltViewModel
internal class ImportViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val reader: ImportFileReader,
        private val service: ImportService,
        categories: CategoryRepository,
    ) : ViewModel() {
        private val draft =
            MutableStateFlow(savedState.get<ByteArray>(DRAFT_KEY)?.let(ImportDraft::fromBytes) ?: ImportDraft())
        private val readCount = MutableStateFlow(0)
        private val isClosed = MutableStateFlow(false)

        /** Why the last request about the import itself was refused, until the screen clears it. */
        val refusal = MutableStateFlow<StorageError?>(null)
        private var reading: Job? = null
        private var starting: Job? = null

        val state: StateFlow<ImportUiState> =
            combine(draft, readCount, categories.observeForScan(), service.current, isClosed, ::stateOf)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), ImportUiState.Loading)

        init {
            onFilesChosen(draft.value.pendingUris)
            viewModelScope.launch {
                draft.collectLatest {
                    delay(SAVE_DELAY_MS)
                    savedState[DRAFT_KEY] = it.toBytes()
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
                    // After a refusal, the preview stays: the user can make room and try again.
                    if (refusal.accepts(service.start(plan))) draft.value = ImportDraft()
                }
        }

        fun stopImport() {
            viewModelScope.launch { refusal.accepts(service.cancel()) }
        }

        fun finish() {
            viewModelScope.launch {
                if (refusal.accepts(service.dismiss())) isClosed.value = true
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
                    isClosed.value = true
                }
            }
        }

        private fun change(transform: (ImportDraft, Category) -> ImportDraft) {
            val category = (state.value as? ImportUiState.Previewing)?.category ?: return
            draft.update { transform(it, category) }
        }
    }

private fun MutableStateFlow<StorageError?>.accepts(result: Outcome<Unit, StorageError>): Boolean {
    value = (result as? Outcome.Failure)?.error
    return result is Outcome.Success
}

private fun stateOf(
    draft: ImportDraft,
    readCount: Int,
    categories: List<Category>,
    run: ImportRun?,
    isClosed: Boolean,
): ImportUiState {
    val category = categories.find { it.id == draft.categoryId }
    return when {
        isClosed -> ImportUiState.Closed
        run?.state == ImportState.RUNNING -> ImportUiState.Running(run)
        run != null -> ImportUiState.Finished(run)
        draft.pendingUris.isNotEmpty() -> ImportUiState.Reading(readCount, draft.pendingUris.size)
        draft.files.isEmpty() && draft.failedFiles.isEmpty() -> ImportUiState.ChoosingFiles
        draft.files.isEmpty() -> ImportUiState.NothingReadable(draft.failedFiles)
        category == null || draft.isChoosingCategory -> ImportUiState.ChoosingCategory(categories)
        else -> ImportUiState.Previewing(draft, category, draft.groupingError(category.settings))
    }
}
