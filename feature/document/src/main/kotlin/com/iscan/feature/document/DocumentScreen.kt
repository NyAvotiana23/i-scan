package com.iscan.feature.document

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Document
import com.iscan.core.model.Organization
import com.iscan.core.model.Part
import com.iscan.core.ui.AddFaceSheet
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.documentLabel
import com.iscan.core.ui.formatDate
import com.iscan.core.ui.R as UiR

/**
 * @param correction opened only to correct: leaving the correction leaves the screen.
 * @param startPart face or page to show first, full screen.
 */
@Composable
internal fun DocumentScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    scans: DocumentScans,
    correction: CorrectionRoute? = null,
    startPart: Long? = null,
    viewModel: DocumentViewModel = hiltViewModel(),
    models: ContentModels = rememberContentModels(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onDeleted)
    when (val current = state) {
        DocumentState.Loading -> {
            Scaffold(topBar = { BackTopBar("", onBack) }) { LoadingState(Modifier.padding(it)) }
        }

        DocumentState.Deleted -> {
            LaunchedEffect(Unit) { close() }
        }

        DocumentState.Missing -> {
            Scaffold(topBar = { BackTopBar("", onBack) }) {
                MessageState(
                    icon = UiR.drawable.ui_error,
                    title = stringResource(R.string.document_missing_title),
                    message = stringResource(R.string.document_missing_message),
                    modifier = Modifier.padding(it),
                )
            }
        }

        is DocumentState.Content -> {
            val navigation = rememberDocumentNavigation(current.document.isBook, correction, onBack, startPart)
            DocumentViews(current, navigation, viewModel, models, scans)
        }
    }
}

@Composable
private fun DocumentViews(
    state: DocumentState.Content,
    navigation: DocumentViewState,
    viewModel: DocumentViewModel,
    models: ContentModels,
    scans: DocumentScans,
) {
    // Kept here to find the same page again after closing one.
    val pageListState = rememberLazyGridState()
    val document = state.document
    var isAddingFace by rememberSaveable { mutableStateOf(false) }
    var croppedPart by rememberSaveable { mutableStateOf<Long?>(null) }
    val menu: @Composable (Long?) -> Unit = { partId ->
        DocumentMenu(document, partId) { action ->
            when (action) {
                is MenuAction.Scan -> action.start(scans)
                is MenuAction.Ask -> navigation.dialog = action.dialog
                MenuAction.Reorder -> navigation.view = DocumentView.REORDER
                MenuAction.ChangeLabel -> models.editor.open(EditTarget.Label)
                is MenuAction.Crop -> croppedPart = action.partId
            }
        }
    }

    BackHandler(enabled = navigation.canGoBack, onBack = navigation::back)
    when (navigation.view) {
        DocumentView.REORDER -> {
            ReorderScreen(document, state.refusal, viewModel::reorder, onDone = navigation::back)
        }

        DocumentView.PAGES -> {
            val actions = PageListActions(navigation::back, navigation::openPage) { scans.addParts(document.id) }
            PageListScreen(document, models, actions, menu = { menu(null) }, gridState = pageListState)
        }

        DocumentView.IMAGES -> {
            val actions = ViewerActions(navigation::back, navigation::correct, { isAddingFace = true }) { menu(it) }
            ViewerScreen(state, navigation.openedPage, navigation.isCorrecting, models, actions)
        }
    }
    if (isAddingFace) {
        AddFaceSheet({ scans.addParts(document.id) }, viewModel::addFaces, onDismiss = { isAddingFace = false })
    }
    CropEditor(document, croppedPart, viewModel) { croppedPart = null }
    LabelEditor(models)
    DocumentDialogs(state, navigation.dialog, viewModel, onDismiss = { navigation.dialog = null })
}

/** Frame over the image of [partId], when the user asked to crop it. */
@Composable
private fun CropEditor(
    document: Document,
    partId: Long?,
    viewModel: DocumentViewModel,
    onClose: () -> Unit,
) {
    val image =
        document.parts
            .firstOrNull { it.id == partId }
            ?.images
            ?.singleOrNull()
    val cacheDir = LocalContext.current.cacheDir
    if (partId == null || image == null) return
    CropDialog(
        file = image.file,
        onCrop = { box ->
            viewModel.crop(partId, image.file, box, cacheDir)
            onClose()
        },
        onDismiss = onClose,
    )
}

internal val Document.isBook: Boolean
    get() = category.settings.organization == Organization.PAGES

@Composable
internal fun Document.title(): String = documentLabel(label, ocrStatus)

@Composable
internal fun Document.subtitle(): String = "$code · ${formatDate(addedAt)}"

@Composable
internal fun Document.partName(part: Part): String =
    part.name ?: stringResource(if (isBook) R.string.document_page else R.string.document_face, part.position)
