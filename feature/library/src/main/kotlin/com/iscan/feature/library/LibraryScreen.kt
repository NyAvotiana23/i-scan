package com.iscan.feature.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.BatchId
import com.iscan.core.model.SearchScope
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.CategoryPickerDialog
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.DiscardScanDialog
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.TagPicker
import com.iscan.core.ui.documentErrorMessage
import com.iscan.core.ui.isTypingInShortWindow
import com.iscan.core.ui.R as UiR

private const val HEIGHT_BELOW_NOTICES = 0.6f

internal enum class LibraryDialog { DELETE, MOVE, TAGS }

@Composable
internal fun LibraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    links: LibraryLinks,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<LibraryDialog?>(null) }
    val isSelecting = state?.isSelecting == true

    // Tells Android when the start is really over: with the documents, not with an empty frame.
    ReportDrawnWhen { state != null }
    BackHandler(enabled = isSelecting, onBack = viewModel::clearSelection)
    Scaffold(
        topBar = {
            if (isSelecting) {
                SelectionTopBar(state?.selection.orEmpty().size, viewModel::clearSelection) {
                    SelectionAction(UiR.drawable.ui_file_export, R.string.library_export) {
                        links.onExport(state?.selection.orEmpty())
                    }
                    SelectionActions(onChoose = { dialog = it })
                }
            } else if (!isTypingInShortWindow()) {
                LibraryTopBar(links)
            }
        },
        bottomBar = {
            BottomActions {
                PrimaryAction(stringResource(R.string.library_scan), onScan, icon = UiR.drawable.ui_document_scanner)
            }
        },
    ) { padding ->
        val current = state
        if (current == null) {
            LoadingState(Modifier.padding(padding))
        } else {
            LibraryContent(current, viewModel, onDocument, Modifier.padding(padding))
            LibraryDialogs(current, dialog, viewModel, onDismiss = { dialog = null })
        }
    }
}

@Composable
private fun LibraryContent(
    state: LibraryState,
    viewModel: LibraryViewModel,
    onDocument: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interrupted by viewModel.interrupted.collectAsStateWithLifecycle()
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize()) {
        if (state.canSearch) SearchField(viewModel.query)
        if (state.filters.isNotEmpty()) {
            LibraryFilters(state, viewModel.query)
        }
        LibraryList(state, interrupted, viewModel, onDocument, onDiscard = { discarding = it.value })
    }
    // Closes by itself if the scan was saved in the meantime.
    interrupted.pending.firstOrNull { it.batchId.value == discarding }?.let { scan ->
        DiscardScanDialog(
            onConfirm = { viewModel.discardInterrupted(scan.batchId) },
            onDismiss = { discarding = null },
        )
    }
}

@Composable
private fun LibraryList(
    state: LibraryState,
    interrupted: InterruptedScans,
    viewModel: LibraryViewModel,
    onDocument: (Long) -> Unit,
    onDiscard: (BatchId) -> Unit,
) {
    // Another search starts at its first result.
    val listState = rememberSaveable(state.query, saver = LazyListState.Saver) { LazyListState() }
    StayAtTop(listState, firstKey = interrupted.firstKey ?: state.documents.firstOrNull()?.id)

    LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(bottom = 8.dp)) {
        interruptedNotices(
            interrupted = interrupted,
            onDismissRecovered = viewModel::dismissRecovered,
            onRetry = viewModel::retryInterrupted,
            onDiscard = onDiscard,
        )
        if (state.documents.isEmpty()) {
            item {
                EmptyLibrary(state, Modifier.fillParentMaxHeight(interrupted.shareLeft))
            }
        }
        items(state.documents, key = { it.id }) { document ->
            DocumentRow(
                document = document,
                tags = state.tags.namesOf(document.id),
                isSelected = document.id in state.selection,
                onOpen = onDocument.takeUnless { state.isSelecting },
                onToggle = viewModel::toggle,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

/** Share of the screen for the empty message: it stays visible under one or two notices. */
private val InterruptedScans.shareLeft: Float
    get() = if (firstKey == null) 1f else HEIGHT_BELOW_NOTICES

/** Without this, a list at the top would follow its first item down and hide what was just added above. */
@Composable
private fun StayAtTop(
    listState: LazyListState,
    firstKey: Any?,
) {
    val previousKey = remember { mutableStateOf(firstKey) }
    SideEffect {
        if (previousKey.value != firstKey) {
            previousKey.value = firstKey
            if (listState.firstVisibleItemIndex == 0) listState.requestScrollToItem(0)
        }
    }
}

@Composable
private fun EmptyLibrary(
    state: LibraryState,
    modifier: Modifier = Modifier,
) {
    when {
        state.query.isNotBlank() -> {
            val help =
                when {
                    state.isFiltered -> R.string.library_no_result_filtered
                    state.scope != SearchScope.EVERYTHING -> R.string.library_no_result_scope
                    else -> R.string.library_no_result_message
                }
            MessageState(
                icon = UiR.drawable.ui_search,
                // Without the words typed: TalkBack would repeat it at each letter.
                title = stringResource(R.string.library_no_result_title),
                message = stringResource(help),
                modifier = modifier,
            )
        }

        state.isFiltered -> {
            MessageState(
                icon = UiR.drawable.ui_label,
                title = stringResource(R.string.library_empty_filter_title),
                message = stringResource(R.string.library_empty_filter_message),
                modifier = modifier,
            )
        }

        else -> {
            MessageState(
                icon = R.drawable.library_empty,
                title = stringResource(R.string.library_empty_title),
                message = stringResource(R.string.library_empty_message),
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun LibraryDialogs(
    state: LibraryState,
    dialog: LibraryDialog?,
    viewModel: LibraryViewModel,
    onDismiss: () -> Unit,
) {
    val count = state.selection.size
    when {
        state.refusal != null -> {
            RefusalDialog(documentErrorMessage(state.refusal), viewModel::dismissRefusal)
        }

        dialog == LibraryDialog.DELETE && count > 0 -> {
            DeleteDialog(
                title = pluralStringResource(R.plurals.library_delete_title, count, count),
                message = pluralStringResource(R.plurals.library_delete_message, count),
                onConfirm = {
                    viewModel.deleteSelection()
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        dialog == LibraryDialog.TAGS && count > 0 -> {
            TagPicker(state.selection, onDismiss)
        }

        dialog == LibraryDialog.MOVE && count > 0 -> {
            CategoryPickerDialog(
                categories = state.moveTargets,
                onSelect = { categoryId ->
                    viewModel.moveSelection(categoryId)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
    }
}
