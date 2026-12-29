package com.iscan.feature.scan

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
        private val photoMode: PhotoMode,
    ) : ViewModel() {
        private val session = CaptureSession(savedState).apply { if (isPhoto == null) isPhoto = photoMode.isOn }
        private val mutableState = MutableStateFlow<CaptureState>(CaptureState.Preparing)
        val state: StateFlow<CaptureState> = mutableState.asStateFlow()
        private var following: Job? = null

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
            val limit = session.pageLimit(categories, documents)
            if (limit == null || limit < 1) {
                mutableState.value = CaptureState.TargetMissing
            } else if (session.isPhoto == true) {
                val uri = photoMode.newPhoto()
                session.photo = uri.toString()
                mutableState.value = CaptureState.Ready(PhotoLaunch(uri))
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
            session.startBatch(DocumentSource.SCAN)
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

        /** Answer of the camera: true once the photo is written. */
        fun onPhotoResult(isTaken: Boolean) {
            val photo = session.photo
            onScanResult(if (isTaken && photo != null) ScanResult.Scanned(listOf(ImageUri(photo))) else ScanResult.Cancelled)
        }

        /** The scanner always answers before the screen comes back: without an answer, it is no longer there. */
        fun onScreenResumed() {
            if (state.value == CaptureState.Scanning) onScanResult(ScanResult.Failed)
        }

        fun save() {
            session.step = CaptureSession.Step.SAVING
            mutableState.value = CaptureState.Saving(session.images.size)
            viewModelScope.launch {
                when (val outcome = session.saveImages(documents)) {
                    is Outcome.Success -> {
                        session.firstPartId = outcome.value?.let { session.firstNewPart(it, documents) }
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

        /** Images already kept on the phone stay there for the home screen, which offers to save them. */
        fun leaveScan(isDiscarded: Boolean = false) {
            val batch = state.value.pendingBatch
            if (isDiscarded && batch != null) viewModelScope.launch { recovery.discard(batch) }
            session.images = emptyList()
            if (session.saved == null) {
                mutableState.value = CaptureState.Closed
            } else {
                session.step = CaptureSession.Step.SAVED
                viewModelScope.launch { showSaved() }
            }
        }

        /** Opens the scanner again: next document of the same category, or more faces or pages of the same one. */
        fun scanNext(
            document: Document,
            isSameDocument: Boolean = document.category.settings.organization == Organization.PAGES,
        ) {
            following?.cancel()
            if (isSameDocument) {
                session.aimAt(ScanTarget.MORE_PARTS, document.id)
            } else {
                session.aimAt(ScanTarget.NEW_DOCUMENT, document.category.id)
            }
            retryPreparation(session.ignoresLowSpace)
        }

        /** Adds images of the gallery to the same document. */
        fun importFaces(
            document: Document,
            images: List<ImageUri>,
        ) {
            following?.cancel()
            session.aimAt(ScanTarget.MORE_PARTS, document.id)
            session.startBatch(DocumentSource.IMPORT)
            session.images = images
            save()
        }

        private suspend fun showSaved() {
            val missing = session.saved?.missingImages.orEmpty()
            val updates = session.saved?.let { documents.observe(it.documentId) } ?: flowOf(null)
            val document = updates.first()
            // Faces added from the detail screen: go straight back to it.
            val isSingleAddition =
                !session.wasConfirmed &&
                    session.target == ScanTarget.MORE_PARTS &&
                    document?.category?.settings?.organization == Organization.FACES &&
                    missing.isEmpty()
            if (document == null || isSingleAddition) {
                mutableState.value = CaptureState.Closed
                return
            }
            session.wasConfirmed = true
            mutableState.value = CaptureState.Saved(document, missing, session.firstPartId)
            // The text is read while the confirmation is shown: its label can then be corrected.
            following?.cancel()
            following =
                viewModelScope.launch {
                    updates.filterNotNull().collect {
                        mutableState.value =
                            CaptureState.Saved(it, missing, session.firstPartId)
                    }
                }
        }
    }

private suspend fun CaptureSession.pageLimit(
    categories: CategoryRepository,
    documents: DocumentRepository,
): Int? =
    when (target) {
        ScanTarget.NEW_DOCUMENT -> {
            categories
                .observe(targetId)
                .first()
                ?.settings
                ?.scanLimit
        }

        ScanTarget.MORE_PARTS -> {
            documents.observe(targetId).first()?.scanLimit
        }

        ScanTarget.MORE_IMAGES, ScanTarget.REPLACE_PART -> {
            1
        }
    }

/** New faces and pages are the last ones, one for each image that could be read. */
private suspend fun CaptureSession.firstNewPart(
    scan: SavedScan,
    documents: DocumentRepository,
): Long? {
    val parts =
        documents
            .observe(scan.documentId)
            .first()
            ?.parts
            .orEmpty()
    return parts.takeLast(images.size - scan.missingImages.size).firstOrNull()?.id
}

/** Returns what to show afterwards, or null when the screen that asked for the scan shows it. */
private suspend fun CaptureSession.saveImages(documents: DocumentRepository): Outcome<SavedScan?, DocumentError> {
    val id = targetId
    val batch = batchId
    val image = images.firstOrNull() ?: return Outcome.Failure(DocumentError.NoImage)
    return when (target) {
        ScanTarget.NEW_DOCUMENT -> documents.create(id, images, source, batch)
        ScanTarget.MORE_PARTS -> documents.addParts(id, images, source, batch)
        ScanTarget.MORE_IMAGES -> documents.addImage(id, image, batchId = batch).withoutDocument()
        ScanTarget.REPLACE_PART -> documents.replacePart(id, image, batchId = batch).withoutDocument()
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
