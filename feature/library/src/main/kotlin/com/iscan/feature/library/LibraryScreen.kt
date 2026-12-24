package com.iscan.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.CategoryPickerDialog
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.documentErrorMessage
import com.iscan.core.ui.R as UiR

private enum class LibraryDialog { DELETE, MOVE }

@Composable
internal fun LibraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    onCategories: () -> Unit,
    onSettings: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<LibraryDialog?>(null) }
    val isSelecting = state?.isSelecting == true

    BackHandler(enabled = isSelecting, onBack = viewModel::clearSelection)
    Scaffold(
        topBar = {
            if (isSelecting) {
                SelectionTopBar(
                    count = state?.selection.orEmpty().size,
                    onClose = viewModel::clearSelection,
                    onMove = { dialog = LibraryDialog.MOVE },
                    onDelete = { dialog = LibraryDialog.DELETE },
                )
            } else {
                LibraryTopBar(onCategories, onSettings)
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
    Column(modifier.fillMaxSize()) {
        InterruptedNotices(viewModel)
        if (state.canSearch) {
            val query by viewModel.query.collectAsStateWithLifecycle()
            SearchField(query, viewModel::search)
        }
        if (state.filters.isNotEmpty()) {
            CategoryFilters(state.filters, state.filter, viewModel::filterBy)
        }
        if (state.documents.isEmpty()) {
            EmptyLibrary(state)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                items(state.documents, key = { it.id }) { document ->
                    DocumentRow(
                        document = document,
                        isSelected = document.id in state.selection,
                        isSelecting = state.isSelecting,
                        onOpen = onDocument,
                        onToggle = viewModel::toggle,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLibrary(state: LibraryState) {
    when {
        state.query.isNotBlank() -> {
            val isFiltered = state.filter != null
            val help = if (isFiltered) R.string.library_no_result_filtered else R.string.library_no_result_message
            MessageState(
                icon = UiR.drawable.ui_search,
                title = stringResource(R.string.library_no_result_title, state.query.trim()),
                message = stringResource(help),
            )
        }

        state.filter != null -> {
            MessageState(
                icon = UiR.drawable.ui_category,
                title = stringResource(R.string.library_empty_filter_title),
                message = stringResource(R.string.library_empty_filter_message),
            )
        }

        else -> {
            MessageState(
                icon = R.drawable.library_empty,
                title = stringResource(R.string.library_empty_title),
                message = stringResource(R.string.library_empty_message),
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
