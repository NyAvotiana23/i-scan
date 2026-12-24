package com.iscan.feature.scan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.SavedScan
import com.iscan.core.model.ScanPreparation
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.ScanResult
import com.iscan.core.model.ScannerProblem
import com.iscan.core.model.StorageMonitor
import com.iscan.core.scanner.DocumentScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class CaptureViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        val scanner: DocumentScanner,
        private val categories: CategoryRepository,
        private val documents: DocumentRepository,
        private val storage: StorageMonitor,
        private val recovery: ScanRecovery,
    ) : ViewModel() {
        private val session = CaptureSession(savedState)
        private val mutableState = MutableStateFlow<CaptureState>(CaptureState.Preparing)
        val state: StateFlow<CaptureState> = mutableState.asStateFlow()

        init {
            // Android can recreate this view model while the scanner is open, or while images are being saved.
            when (session.step) {
                CaptureSession.Step.PREPARING -> Unit
                CaptureSession.Step.SCANNING -> mutableState.value = CaptureState.Scanning
                CaptureSession.Step.SAVING -> save()
                CaptureSession.Step.SAVED -> viewModelScope.launch { showSaved() }
            }
        }

        /** Runs while the screen shows [CaptureState.Preparing]; [openScanner] receives the page limit. */
        suspend fun prepare(openScanner: (pageLimit: Int) -> Flow<ScanPreparation>) {
            if (!session.ignoresLowSpace && !storage.hasSpaceForScan()) {
                mutableState.value = CaptureState.LowSpace
                return
            }
            val limit = pageLimit()
            if (limit == null || limit < 1) {
                mutableState.value = CaptureState.TargetMissing
            } else {
                openScanner(limit).collect { mutableState.value = it.toState() }
            }
        }

        fun retryPreparation(ignoreLowSpace: Boolean = false) {
            session.ignoresLowSpace = ignoreLowSpace
            session.step = CaptureSession.Step.PREPARING
            mutableState.value = CaptureState.Preparing
        }

        fun onScannerOpened() {
            session.startBatch()
            session.step = CaptureSession.Step.SCANNING
            mutableState.value = CaptureState.Scanning
        }

        fun onScanResult(result: ScanResult) {
            when (result) {
                is ScanResult.Scanned -> {
                    session.images = result.images
                    save()
                }

                ScanResult.Cancelled -> {
                    leaveScan()
                }

                ScanResult.Failed -> {
                    session.step = CaptureSession.Step.PREPARING
                    mutableState.value = CaptureState.Unavailable(ScannerProblem.UNKNOWN)
                }
            }
        }

        fun save() {
            val images = session.images
            session.step = CaptureSession.Step.SAVING
            mutableState.value = CaptureState.Saving(images.size)
            viewModelScope.launch {
                when (val outcome = saveImages(images)) {
                    is Outcome.Success -> {
                        session.images = emptyList()
                        session.saved = outcome.value
                        session.step = CaptureSession.Step.SAVED
                        showSaved()
                    }

                    is Outcome.Failure -> {
                        mutableState.value = CaptureState.NotSaved(outcome.error)
                    }
                }
            }
        }

        /** Gives up images that could not be saved, or a scan that was cancelled. */
        fun leaveScan() {
            val error = (state.value as? CaptureState.NotSaved)?.error as? DocumentError.Storage
            error?.pendingBatch?.let { batch -> viewModelScope.launch { recovery.discard(batch) } }
            session.images = emptyList()
            if (session.saved == null) {
                mutableState.value = CaptureState.Closed
            } else {
                session.step = CaptureSession.Step.SAVED
                viewModelScope.launch { showSaved() }
            }
        }

        /** Opens the scanner again: next document of the same category, or next pages of the same book. */
        fun scanNext(document: Document) {
            when (document.category.settings.organization) {
                Organization.FACES -> session.aimAt(ScanTarget.NEW_DOCUMENT, document.category.id)
                Organization.PAGES -> session.aimAt(ScanTarget.MORE_PARTS, document.id)
            }
            retryPreparation(session.ignoresLowSpace)
        }

        private suspend fun pageLimit(): Int? =
            when (session.target) {
                ScanTarget.NEW_DOCUMENT -> {
                    categories
                        .observe(session.targetId)
                        .first()
                        ?.settings
                        ?.scanLimit
                }

                ScanTarget.MORE_PARTS -> {
                    documents.observe(session.targetId).first()?.scanLimit
                }

                ScanTarget.MORE_IMAGES, ScanTarget.REPLACE_PART -> {
                    1
                }
            }

        /** Returns what to show afterwards, or null when the screen that asked for the scan shows it. */
        private suspend fun saveImages(images: List<ImageUri>): Outcome<SavedScan?, DocumentError> {
            val id = session.targetId
            val batch = session.batchId
            val image = images.firstOrNull() ?: return Outcome.Failure(DocumentError.NoImage)
            return when (session.target) {
                ScanTarget.NEW_DOCUMENT -> documents.create(id, images, batchId = batch)
                ScanTarget.MORE_PARTS -> documents.addParts(id, images, batchId = batch)
                ScanTarget.MORE_IMAGES -> documents.addImage(id, image, batchId = batch).withoutDocument()
                ScanTarget.REPLACE_PART -> documents.replacePart(id, image, batchId = batch).withoutDocument()
            }
        }

        private suspend fun showSaved() {
            val missing = session.saved?.missingImages.orEmpty()
            val updates = session.saved?.let { documents.observe(it.documentId) } ?: flowOf(null)
            val document = updates.first()
            // Faces added from the detail screen: go straight back to it.
            val isSingleAddition =
                session.target == ScanTarget.MORE_PARTS &&
                    document?.category?.settings?.organization == Organization.FACES &&
                    missing.isEmpty()
            if (document == null || isSingleAddition) {
                mutableState.value = CaptureState.Closed
                return
            }
            val saved = CaptureState.Saved(document, missing)
            mutableState.value = saved
            // The text is read meanwhile: its label can then be corrected. Stops as soon as another scan starts.
            updates
                .filterNotNull()
                .takeWhile { (state.value as? CaptureState.Saved)?.document?.id == document.id }
                .collect { mutableState.value = saved.copy(document = it) }
        }
    }

private fun Outcome<Unit, DocumentError>.withoutDocument(): Outcome<SavedScan?, DocumentError> =
    when (this) {
        is Outcome.Success -> Outcome.Success(null)
        is Outcome.Failure -> this
    }

private fun ScanPreparation.toState(): CaptureState =
    when (this) {
        is ScanPreparation.Downloading -> CaptureState.Downloading(percent)
        is ScanPreparation.Ready -> CaptureState.Ready(launch)
        is ScanPreparation.Unavailable -> CaptureState.Unavailable(problem)
    }
