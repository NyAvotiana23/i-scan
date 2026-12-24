package com.iscan.feature.document

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Document
import com.iscan.core.model.Organization
import com.iscan.core.model.Part
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.documentLabel
import com.iscan.core.ui.formatDate
import kotlinx.coroutines.flow.merge
import com.iscan.core.ui.R as UiR

/** Both follow the same document as [DocumentViewModel]. */
internal class ContentModels(
    val content: ContentViewModel,
    val editor: EditorViewModel,
)

/** @param startsCorrecting opened only to correct: leaving the correction leaves the screen. */
@Composable
internal fun DocumentScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    scans: DocumentScans,
    startsCorrecting: Boolean = false,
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
            val navigation = rememberDocumentNavigation(current.document.isBook, startsCorrecting, onBack)
            DocumentViews(current, navigation, viewModel, models, scans)
        }
    }
}

@Composable
private fun rememberContentModels(): ContentModels {
    val content: ContentViewModel = hiltViewModel()
    val editor: EditorViewModel = hiltViewModel()
    return remember(content, editor) { ContentModels(content, editor) }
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
    val menu: @Composable (Long?) -> Unit = { partId ->
        DocumentMenu(document, partId) { action ->
            when (action) {
                is MenuAction.Scan -> action.start(scans)
                is MenuAction.Ask -> navigation.dialog = action.dialog
                MenuAction.Reorder -> navigation.view = DocumentView.REORDER
                MenuAction.ChangeLabel -> models.editor.open(EditTarget.Label)
            }
        }
    }
    val messages =
        remember(models) { merge(models.content.messages, models.editor.messages) }
    val messageHost = @Composable { MessageHost(messages) { models.content.correct(Correction.Undo()) } }

    BackHandler(enabled = navigation.canGoBack, onBack = navigation::back)
    when (navigation.view) {
        DocumentView.REORDER -> {
            ReorderScreen(document, state.refusal, viewModel::reorder, onDone = navigation::back)
        }

        DocumentView.PAGES -> {
            PageListScreen(
                document = document,
                models = models,
                actions =
                    PageListActions(
                        onBack = navigation::back,
                        onPage = navigation::openPage,
                        onContinue = { scans.addParts(document.id) },
                    ),
                menu = { menu(null) },
                messages = messageHost,
                gridState = pageListState,
            )
        }

        DocumentView.IMAGES -> {
            ViewerScreen(
                document = document,
                firstPartId = navigation.openedPage,
                isCorrecting = navigation.isCorrecting,
                models = models,
                actions =
                    ViewerActions(
                        onBack = navigation::back,
                        onCorrect = { navigation.isCorrecting = true },
                        menu = { menu(it) },
                        messages = messageHost,
                    ),
            )
        }
    }
    LabelEditor(models)
    DocumentDialogs(state, navigation.dialog, viewModel, onDismiss = { navigation.dialog = null })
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
