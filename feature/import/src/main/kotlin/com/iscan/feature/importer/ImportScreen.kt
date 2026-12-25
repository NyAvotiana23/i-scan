package com.iscan.feature.importer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.storageErrorText

/** Not the photo picker of Android: it hides the names of the files, which give their order. */
private val IMAGE_TYPES = arrayOf("image/*")

private val FILE_TYPES =
    arrayOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "application/pdf")

@Composable
internal fun ImportScreen(
    onClose: () -> Unit,
    onNewCategory: () -> Unit,
    viewModel: ImportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    // Registered whatever the step: after Android closed the application, the files arrive before the state.
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris -> viewModel.onChosen(uris) }

    LaunchedEffect(state) { if (state == ImportUiState.Closed) close() }
    BackHandler(enabled = state != ImportUiState.Closed, onBack = viewModel::back)
    ImportStep(
        state = state,
        viewModel = viewModel,
        onPhotos = { picker.launch(IMAGE_TYPES) },
        onFiles = { picker.launch(FILE_TYPES) },
        onNewCategory = onNewCategory,
    )
    val refusal by viewModel.refusal.collectAsStateWithLifecycle()
    refusal?.let { RefusalDialog(refusalText(it), onDismiss = { viewModel.refusal.value = null }) }
}

@Composable
private fun refusalText(refusal: ImportRefusal): String =
    when (refusal) {
        is ImportRefusal.Storage -> stringResource(storageErrorText(refusal.error))
        ImportRefusal.OtherImport -> stringResource(R.string.import_other)
    }

private fun ImportViewModel.onChosen(uris: List<Uri>) = onFilesChosen(uris.map { it.toString() })

@Composable
private fun ImportStep(
    state: ImportUiState,
    viewModel: ImportViewModel,
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onNewCategory: () -> Unit,
) {
    when (state) {
        ImportUiState.Loading, ImportUiState.Closed -> {
            LoadingStep(viewModel::back)
        }

        ImportUiState.ChoosingFiles -> {
            FilesStep(onPhotos, onFiles, viewModel::back)
        }

        is ImportUiState.Reading -> {
            ReadingStep(state.done, state.total, viewModel::back)
        }

        is ImportUiState.NothingReadable -> {
            NothingReadableStep(state.failedFiles, viewModel::back)
        }

        is ImportUiState.ChoosingCategory -> {
            CategoryStep(state, viewModel::chooseCategory, onNewCategory, viewModel::back)
        }

        is ImportUiState.Previewing -> {
            PreviewStep(state, viewModel)
        }

        is ImportUiState.Running -> {
            ProgressStep(state.run, { viewModel.control { cancel() } }, viewModel::back)
        }

        is ImportUiState.Suspended -> {
            SuspendedStep(
                run = state.run,
                onRetry = { viewModel.control { retry() } },
                onStop = { viewModel.control { cancel() } },
                onLeave = viewModel::back,
            )
        }

        is ImportUiState.Finished -> {
            ReportStep(state.run, viewModel::finish)
        }
    }
}
