package com.iscan.feature.scan

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ScanResult
import com.iscan.core.ui.BackTopBar

private const val PERCENT = 100f

@Composable
internal fun CaptureScreen(
    onClose: () -> Unit,
    onFinish: (documentId: Long) -> Unit,
    onView: (documentId: Long) -> Unit,
    onCorrect: (documentId: Long, partId: Long?) -> Unit,
    onPart: (documentId: Long, partId: Long) -> Unit,
    viewModel: CaptureViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScannerHost(state, viewModel, onClose)

    when (val current = state) {
        is CaptureState.Saved -> {
            val document = current.document
            ConfirmationScreen(
                document = document,
                missingImages = current.missingImages,
                actions =
                    ConfirmationActions(
                        onNext = { viewModel.scanNext(document) },
                        onOpen = { part -> if (part == null) onView(document.id) else onPart(document.id, part) },
                        onCorrect = { onCorrect(document.id, current.firstPartId) },
                        onFinish = { onFinish(document.id) },
                        onScanFaces = { viewModel.scanNext(document, isSameDocument = true) },
                        onImportFaces = { viewModel.importFaces(document, it) },
                    ),
            )
        }

        is CaptureState.Unavailable,
        is CaptureState.NotSaved,
        CaptureState.LowSpace,
        CaptureState.TargetMissing,
        -> {
            CaptureProblemScreen(
                problem = current,
                onRetryScan = viewModel::retryPreparation,
                onRetrySave = viewModel::save,
                onLeave = { viewModel.leaveScan() },
                onDiscard = { viewModel.leaveScan(isDiscarded = true) },
            )
        }

        else -> {
            CaptureProgress(current, onClose)
        }
    }
}

/** Prepares and opens the scanner when the state asks for it. */
@Composable
private fun ScannerHost(
    state: CaptureState,
    viewModel: CaptureViewModel,
    onClose: () -> Unit,
) {
    val activity: Activity? = LocalActivity.current
    val close by rememberUpdatedState(onClose)
    val launcher = rememberLauncherForActivityResult(viewModel.scanner.contract, viewModel::onScanResult)
    // Saved: Android can close the application while the camera is open.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val camera =
        rememberLauncherForActivityResult(TakePicture()) { isTaken ->
            val taken = photo?.takeIf { isTaken }
            viewModel.onScanResult(taken?.let { ScanResult.Scanned(listOf(ImageUri(it))) } ?: ScanResult.Cancelled)
        }
    // The lifecycle of the screen would not do: it also resumes at the end of the opening animation.
    val owner = activity as? LifecycleOwner ?: LocalLifecycleOwner.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME, owner) { viewModel.onScreenResumed() }
    val isPreparing = state == CaptureState.Preparing || state is CaptureState.Downloading

    LaunchedEffect(isPreparing, activity) {
        if (isPreparing && activity != null) {
            viewModel.prepare { pageLimit -> viewModel.scanner.prepare(activity, pageLimit) }
        }
    }
    LaunchedEffect(state) {
        when (state) {
            is CaptureState.Ready -> {
                viewModel.onScannerOpened()
                val launch = state.launch
                if (launch is PhotoLaunch) {
                    photo = launch.uri.toString()
                    camera.launch(launch.uri)
                } else {
                    launcher.launch(launch)
                }
            }

            CaptureState.Closed -> {
                close()
            }

            else -> {}
        }
    }
}

@Composable
private fun CaptureProgress(
    state: CaptureState,
    onClose: () -> Unit,
) {
    BackHandler(enabled = state.mustStay) {}
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.scan_title), onBack = { if (!state.mustStay) onClose() }) },
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val percent = (state as? CaptureState.Downloading)?.percent
            // The texts below already say it to TalkBack.
            val circle = Modifier.clearAndSetSemantics { }
            if (percent == null) {
                CircularProgressIndicator(circle)
            } else {
                CircularProgressIndicator({ percent / PERCENT }, circle)
                Text(stringResource(R.string.scan_downloading_percent, percent))
            }
            ProgressText(state)
        }
    }
}

@Composable
private fun ProgressText(state: CaptureState) {
    if (state is CaptureState.Downloading) {
        Text(
            text = stringResource(R.string.scan_downloading_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
    }
    Text(
        text =
            when (state) {
                is CaptureState.Downloading -> {
                    stringResource(R.string.scan_downloading_message)
                }

                is CaptureState.Saving -> {
                    pluralStringResource(
                        R.plurals.scan_saving,
                        state.imageCount,
                        state.imageCount,
                    )
                }

                else -> {
                    stringResource(R.string.scan_opening)
                }
            },
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
