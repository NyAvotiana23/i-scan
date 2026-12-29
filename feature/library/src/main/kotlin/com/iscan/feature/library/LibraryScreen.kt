package com.iscan.feature.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

internal enum class LibraryDialog { DELETE, MOVE, TAGS, FILE, NEW_FOLDER, RENAME_FOLDER, DELETE_FOLDER }

@Composable
internal fun LibraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    links: LibraryLinks,
    viewModel: LibraryViewModel = hiltViewModel(),
    folderModel: FolderViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<LibraryDialog?>(null) }
    val isSelecting = state?.isSelecting == true
    val openFolder = state?.folders?.current

    // Tells Android when the start is really over: with the documents, not with an empty frame.
    ReportDrawnWhen { state != null }
    LaunchedEffect(openFolder, state == null) { if (state != null) folderModel.follow(openFolder) }
    BackHandler(enabled = isSelecting, onBack = viewModel::clearSelection)
    BackHandler(enabled = !isSelecting && openFolder != null, onBack = viewModel::goUp)
    Scaffold(
        topBar = { LibraryBar(state, viewModel, links, onChoose = { dialog = it }) },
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
            val listLinks = ListLinks(onDocument, onNewFolder = { dialog = LibraryDialog.NEW_FOLDER })
            LibraryContent(current, viewModel, listLinks, Modifier.padding(padding))
            if (folderModel.offersFiling && current.folders.unfiledCount > 0 && current.folders.all.isEmpty()) {
                FilingDialog { name -> folderModel.answerFiling(name, onOpen = viewModel::openFolder) }
            }
            LibraryDialogs(current, dialog, viewModel, onDismiss = { dialog = null })
            FolderDialogs(current, dialog, folderModel, onDismiss = { dialog = null }) { viewModel.clearSelection() }
        }
    }
}

/** What can be done with the scans whose saving was interrupted. */
private class NoticeActions(
    val onDismissRecovered: () -> Unit,
    val onRetry: (BatchId) -> Unit,
    val onDiscard: (BatchId) -> Unit,
)

/** What a tap in the list leads to. */
private class ListLinks(
    val onDocument: (Long) -> Unit,
    val onNewFolder: () -> Unit,
)

/** The selection, a folder, or the list of folders. */
@Composable
private fun LibraryBar(
    state: LibraryState?,
    viewModel: LibraryViewModel,
    links: LibraryLinks,
    onChoose: (LibraryDialog) -> Unit,
) {
    val folders = state?.folders
    when {
        state?.isSelecting == true -> {
            SelectionTopBar(state.selection.size, viewModel::clearSelection) {
                SelectionAction(
                    UiR.drawable.ui_file_export,
                    R.string.library_export,
                ) { links.onExport(state.selection) }
                SelectionAction(R.drawable.library_folder, R.string.library_file) { onChoose(LibraryDialog.FILE) }
                SelectionActions(onChoose)
            }
        }

        isTypingInShortWindow() -> {}

        folders?.current == null -> {
            LibraryTopBar(links)
        }

        else -> {
            FolderTopBar(folders, viewModel::goUp, onChoose)
        }
    }
}

@Composable
private fun LibraryContent(
    state: LibraryState,
    viewModel: LibraryViewModel,
    links: ListLinks,
    modifier: Modifier = Modifier,
    scans: InterruptedViewModel = hiltViewModel(),
) {
    val interrupted by scans.interrupted.collectAsStateWithLifecycle()
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize()) {
        if (state.canSearch) SearchField(viewModel.query)
        if (state.filters.isNotEmpty()) {
            LibraryFilters(state, viewModel.query)
        }
        val notices = NoticeActions(scans::dismissRecovered, scans::retry, onDiscard = { discarding = it.value })
        LibraryList(state, interrupted, viewModel, links, notices)
    }
    // Closes by itself if the scan was saved in the meantime.
    interrupted.pending.firstOrNull { it.batchId.value == discarding }?.let { scan ->
        DiscardScanDialog(
            onConfirm = { scans.discard(scan.batchId) },
            onDismiss = { discarding = null },
        )
    }
}

@Composable
private fun LibraryList(
    state: LibraryState,
    interrupted: InterruptedScans,
    viewModel: LibraryViewModel,
    links: ListLinks,
    notices: NoticeActions,
) {
    // Another search starts at its first result.
    val listState = rememberSaveable(state.query, saver = LazyListState.Saver) { LazyListState() }
    StayAtTop(listState, firstKey = interrupted.firstKey ?: state.documents.firstOrNull()?.id)

    LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(bottom = 8.dp)) {
        interruptedNotices(
            interrupted = interrupted,
            onDismissRecovered = notices.onDismissRecovered,
            onRetry = notices.onRetry,
            onDiscard = notices.onDiscard,
        )
        if (state.documents.isEmpty() && state.folders.children.isEmpty()) {
            item {
                EmptyLibrary(state, Modifier.fillParentMaxHeight(interrupted.shareLeft))
            }
        }
        if (state.query.isBlank()) folderItems(state.folders, viewModel::openFolder, links.onNewFolder)
        items(state.documents, key = { it.id }) { document ->
            DocumentRow(
                document = document,
                tags = state.tags.namesOf(document.id),
                isSelected = document.id in state.selection,
                onOpen = links.onDocument.takeUnless { state.isSelecting },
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
    val empty = emptyTextOf(state)
    // Without the words typed: TalkBack would repeat it at each letter.
    MessageState(empty.icon, stringResource(empty.title), stringResource(empty.message), modifier, photos[empty.title])
}

/** Photos of the empty states that invite to start, by title. The others, such as a search, keep their icon. */
private val photos =
    mapOf(
        R.string.library_empty_title to R.drawable.library_photo_empty,
        R.string.library_no_folder_title to R.drawable.library_photo_no_folder,
        R.string.library_empty_folder_title to R.drawable.library_photo_empty_folder,
    )

private class EmptyText(
    @param:DrawableRes val icon: Int,
    @param:StringRes val title: Int,
    @param:StringRes val message: Int,
)

private fun emptyTextOf(state: LibraryState): EmptyText {
    val isSearching = state.query.isNotBlank()
    return when {
        !isSearching && state.folders.current == null -> {
            EmptyText(R.drawable.library_folder, R.string.library_no_folder_title, R.string.library_no_folder_message)
        }

        !isSearching && !state.isFiltered && state.folders.current != UNFILED -> {
            EmptyText(
                R.drawable.library_folder,
                R.string.library_empty_folder_title,
                R.string.library_empty_folder_message,
            )
        }

        isSearching -> {
            val help =
                when {
                    state.isFiltered -> R.string.library_no_result_filtered
                    state.scope != SearchScope.EVERYTHING -> R.string.library_no_result_scope
                    else -> R.string.library_no_result_message
                }
            EmptyText(UiR.drawable.ui_search, R.string.library_no_result_title, help)
        }

        state.isFiltered -> {
            EmptyText(UiR.drawable.ui_label, R.string.library_empty_filter_title, R.string.library_empty_filter_message)
        }

        else -> {
            EmptyText(R.drawable.library_empty, R.string.library_empty_title, R.string.library_empty_message)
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

/** Folders inside the one shown; at the top, also the documents in no folder. */
private fun LazyListScope.folderItems(
    folders: FolderView,
    onOpen: (Long) -> Unit,
    onNew: () -> Unit,
) {
    if (folders.current == UNFILED) return
    items(folders.children, key = { "folder-${it.id}" }) { folder ->
        FolderRow(folder.name, folders.count(folder.id), onOpen = { onOpen(folder.id) })
    }
    if (folders.current == null && folders.unfiledCount > 0) {
        item(key = "unfiled") {
            FolderRow(stringResource(R.string.library_unfiled), folders.unfiledCount, onOpen = { onOpen(UNFILED) })
        }
    }
    item(key = "new-folder") { NewFolderRow(isInside = folders.current != null, onClick = onNew) }
}

/** Questions about the folders: which one, and with what name. */
@Composable
private fun FolderDialogs(
    state: LibraryState,
    dialog: LibraryDialog?,
    viewModel: FolderViewModel,
    onDismiss: () -> Unit,
    onFiled: () -> Unit,
) {
    val folders = state.folders
    val folder = folders.currentFolder
    val done = { action: () -> Unit ->
        action()
        onDismiss()
    }
    when {
        dialog == LibraryDialog.FILE && state.selection.isNotEmpty() -> {
            FolderPickerDialog(folders, { id -> done { viewModel.file(state.selection, id, onFiled) } }, onDismiss)
        }

        dialog == LibraryDialog.NEW_FOLDER -> {
            val title = if (folder != null) R.string.library_new_subfolder else R.string.library_new_folder
            FolderNameDialog(stringResource(title), "", { done { viewModel.create(it, folders.current) } }, onDismiss)
        }

        dialog == LibraryDialog.RENAME_FOLDER && folder != null -> {
            val title = stringResource(R.string.library_rename_folder)
            FolderNameDialog(title, folder.name, { done { viewModel.rename(folder.id, it) } }, onDismiss)
        }

        dialog == LibraryDialog.DELETE_FOLDER && folder != null -> {
            DeleteDialog(
                title = stringResource(R.string.library_delete_folder_title, folder.name),
                message = stringResource(R.string.library_delete_folder_message),
                onConfirm = { done { viewModel.delete(folder.id) } },
                onDismiss = onDismiss,
            )
        }
    }
}
