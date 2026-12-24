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
import com.iscan.core.ui.R as UiR

/** What the detail shows. A book starts with its list of pages, the others with their first face. */
private enum class DocumentView { MAIN, PAGE, REORDER }

@Composable
internal fun DocumentScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    scans: DocumentScans,
    viewModel: DocumentViewModel = hiltViewModel(),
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
            DocumentContent(current, viewModel, scans, onBack)
        }
    }
}

@Composable
private fun DocumentContent(
    state: DocumentState.Content,
    viewModel: DocumentViewModel,
    scans: DocumentScans,
    onBack: () -> Unit,
) {
    var view by rememberSaveable { mutableStateOf(DocumentView.MAIN) }
    var openedPage by rememberSaveable { mutableStateOf<Long?>(null) }
    var dialog by rememberSaveable { mutableStateOf<DocumentDialog?>(null) }
    // Kept here to find the same page again after closing one.
    val pageListState = rememberLazyGridState()
    val document = state.document
    val isBook = document.isBook

    val menu: @Composable (Long?) -> Unit = { partId ->
        DocumentMenu(document, partId, onReorder = { view = DocumentView.REORDER }, onDialog = { dialog = it })
    }

    BackHandler(enabled = view != DocumentView.MAIN) { view = DocumentView.MAIN }
    when {
        view == DocumentView.REORDER -> {
            ReorderScreen(document, state.refusal, viewModel::reorder, onDone = { view = DocumentView.MAIN })
        }

        isBook && view == DocumentView.MAIN -> {
            PageListScreen(
                document = document,
                onBack = onBack,
                onPage = { partId ->
                    openedPage = partId
                    view = DocumentView.PAGE
                },
                onContinue = { scans.addParts(document.id) },
                menu = { menu(null) },
                gridState = pageListState,
            )
        }

        else -> {
            ViewerScreen(
                document = document,
                firstPartId = openedPage.takeIf { isBook },
                onBack = { if (isBook) view = DocumentView.MAIN else onBack() },
                scans = scans,
                menu = { partId -> menu(partId) },
            )
        }
    }
    DocumentDialogs(state, dialog, viewModel, onDismiss = { dialog = null })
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
