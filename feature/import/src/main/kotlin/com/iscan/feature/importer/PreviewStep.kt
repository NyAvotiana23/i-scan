package com.iscan.feature.importer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.ImportPreview
import com.iscan.core.importer.maxKeptFiles
import com.iscan.core.model.Outcome
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.ReorderableList
import com.iscan.core.ui.R as UiR

/** The preview, or one of the two screens opened from it. */
@Composable
internal fun PreviewStep(
    state: ImportUiState.Previewing,
    viewModel: ImportViewModel,
) {
    var editedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var isShowingLeftOut by rememberSaveable { mutableStateOf(false) }
    val documents =
        state.draft.preview
            ?.documents
            .orEmpty()
    // Null again once the last image of the document has been removed.
    val edited = documents.find { it.id == editedId }

    CompositionLocalProvider(LocalPdfThumbnails provides rememberPdfThumbnails()) {
        when {
            edited != null -> {
                DraftEditor(
                    document = edited,
                    number = documents.indexOf(edited) + 1,
                    category = state.category,
                    onEdit = viewModel::edit,
                    onDone = { editedId = null },
                )
            }

            isShowingLeftOut -> {
                LeftOutScreen(state.draft, viewModel::restore, onDone = { isShowingLeftOut = false })
            }

            else -> {
                PreviewList(
                    state = state,
                    viewModel = viewModel,
                    onOpen = { editedId = it },
                    onLeftOut = { isShowingLeftOut = true },
                )
            }
        }
    }
}

@Composable
private fun PreviewList(
    state: ImportUiState.Previewing,
    viewModel: ImportViewModel,
    onOpen: (Int) -> Unit,
    onLeftOut: () -> Unit,
) {
    var isGrouping by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            BackTopBar(stringResource(R.string.import_preview_title), viewModel::back, state.category.settings.name)
        },
        bottomBar = { StartAction(state.draft, viewModel::start) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PreviewSummary(state.draft, onGrouping = { isGrouping = true }, onLeftOut)
            HorizontalDivider()
            PreviewContent(state, viewModel, onOpen, Modifier.weight(1f))
        }
    }
    if (isGrouping) {
        GroupingDialog(
            draft = state.draft,
            settings = state.category.settings,
            onApply = { grouping, pdfPages ->
                viewModel.group(grouping, pdfPages)
                isGrouping = false
            },
            onDismiss = { isGrouping = false },
        )
    }
}

@Composable
private fun StartAction(
    draft: ImportDraft,
    onStart: () -> Unit,
) {
    val count =
        draft.preview
            ?.documents
            .orEmpty()
            .size
    val text =
        if (count == 0) {
            stringResource(R.string.import_start_none)
        } else {
            pluralStringResource(R.plurals.import_start, count, count)
        }
    BottomActions { PrimaryAction(text, onStart, enabled = count > 0) }
}

@Composable
private fun PreviewSummary(
    draft: ImportDraft,
    onGrouping: () -> Unit,
    onLeftOut: () -> Unit,
) {
    SummaryRow(
        title = groupingName(draft.grouping),
        detail = stringResource(R.string.import_change_grouping),
        icon = UiR.drawable.ui_edit,
        onClick = onGrouping,
    )
    if (draft.included.size > maxKeptFiles) {
        HelpText(
            text = stringResource(R.string.import_keep_open, maxKeptFiles),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    val leftOut = draft.leftOut.size + draft.failedFiles.size
    if (leftOut > 0) {
        SummaryRow(
            title = pluralStringResource(R.plurals.import_left_out, leftOut, leftOut),
            detail = stringResource(R.string.import_left_out_see),
            icon = UiR.drawable.ui_error,
            onClick = onLeftOut,
        )
    }
}

@Composable
private fun SummaryRow(
    title: String,
    detail: String,
    icon: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            HelpText(detail)
        }
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PreviewContent(
    state: ImportUiState.Previewing,
    viewModel: ImportViewModel,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = state.draft.preview
    when {
        state.error != null -> {
            GroupingProblem(state.error, onSplit = { viewModel.group(state.draft.grouping, it) }, modifier)
        }

        preview == null || preview.documents.isEmpty() -> {
            MessageState(
                icon = UiR.drawable.ui_image,
                title = stringResource(R.string.import_empty_title),
                message = stringResource(R.string.import_empty_message),
                modifier = modifier,
            )
        }

        else -> {
            DraftList(preview, state, viewModel, onOpen, modifier)
        }
    }
}

@Composable
private fun DraftList(
    preview: ImportPreview,
    state: ImportUiState.Previewing,
    viewModel: ImportViewModel,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val numbers = preview.documents.withIndex().associate { (index, document) -> document.id to index + 1 }
    ReorderableList(
        items = preview.documents,
        key = { it.id.toLong() },
        name = { stringResource(R.string.import_document, numbers.getValue(it.id)) },
        onReorder = { ids -> viewModel.edit { it.reorderDocuments(ids.map(Long::toInt)) } },
        modifier = modifier,
    ) { document, rowModifier, handle ->
        val number = numbers.getValue(document.id)
        val next = preview.documents.getOrNull(number)
        DraftRow(
            document = document,
            number = number,
            category = state.category,
            actions =
                DraftActions(
                    onOpen = { onOpen(document.id) },
                    onRemove = { viewModel.edit { it.removeDocument(document.id) } },
                    onMerge =
                        next?.let { { viewModel.edit { it.merging(document.id, next.id) } } },
                    canMerge =
                        preview.maxFaces.let {
                            it == null || document.pages.size + (next?.pages?.size ?: 0) <= it
                        },
                ),
            modifier = rowModifier,
            handle = handle,
        )
    }
}

/** The menu only offers this below the face limit; a refusal changes nothing. */
private fun ImportPreview.merging(
    first: Int,
    second: Int,
): ImportPreview = (merge(setOf(first, second)) as? Outcome.Success)?.value ?: this
