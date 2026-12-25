package com.iscan.feature.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.ExportState
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.formatSize
import com.iscan.core.ui.R as UiR

/** Choices, progress, then result: there is only one export at a time, whatever opened the screen. */
@Composable
internal fun ExportScreen(
    links: ExportLinks,
    run: ExportRunViewModel = hiltViewModel(),
) {
    val state by run.state.collectAsStateWithLifecycle()
    when (val current = state) {
        ExportState.Idle -> ExportFormScreen(links)
        is ExportState.WaitingForOcr -> WaitingScreen(current, run::cancel, links.back)
        is ExportState.Running -> RunningScreen(current, run::cancel, links.back)
        is ExportState.Done -> ExportDoneScreen(current.result, run, links.back)
        is ExportState.Failed -> FailedScreen(current.error, run::dismiss)
    }
}

@Composable
private fun ExportFormScreen(
    links: ExportLinks,
    viewModel: ExportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            BackTopBar(stringResource(R.string.export_title), links.back) {
                OptionsMenu(
                    description = stringResource(UiR.string.ui_more_options),
                    actions =
                        listOf(
                            MenuAction(stringResource(R.string.export_manage_prompts), links.prompts),
                            MenuAction(stringResource(R.string.export_manage_presets), links.presets),
                        ),
                )
            }
        },
        bottomBar = { state?.let { OverviewBar(it, viewModel::export) } },
    ) { padding ->
        when (val form = state) {
            null -> LoadingState(Modifier.padding(padding))
            else -> ExportForm(form, viewModel, links, Modifier.padding(padding))
        }
    }
    dialog?.let { ExportDialogs(it, viewModel) }
}

@Composable
private fun ExportForm(
    state: ExportFormState,
    viewModel: ExportViewModel,
    links: ExportLinks,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Presets have their own categories: they would ignore the documents just selected.
        if (state.selection.isEmpty()) PresetSection(state.choices, viewModel::launchPreset)
        ScopeSection(state, viewModel::edit)
        ContentSection(state.draft, viewModel::edit)
        OptionSection(state, viewModel, links)
    }
}

/** What is about to be exported, next to the button that starts it. */
@Composable
private fun OverviewBar(
    state: ExportFormState,
    onExport: () -> Unit,
) {
    val overview = state.overview
    BottomActions {
        Text(overviewText(state), style = MaterialTheme.typography.bodyLarge)
        if (overview != null && overview.unreadCount > 0) {
            Text(
                text = pluralStringResource(R.plurals.export_unread, overview.unreadCount, overview.unreadCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PrimaryAction(
            text = stringResource(R.string.export_start),
            onClick = onExport,
            icon = UiR.drawable.ui_file_export,
            enabled = overview != null && overview.documentCount > 0,
        )
    }
}

@Composable
private fun overviewText(state: ExportFormState): String {
    val overview = state.overview
    val hasNoCategory = state.draft.kind == ScopeKind.CATEGORIES && state.draft.categoryIds.isEmpty()
    return when {
        hasNoCategory -> stringResource(R.string.export_no_category)
        overview == null -> stringResource(R.string.export_counting)
        overview.documentCount == 0 -> stringResource(R.string.export_nothing)
        else -> countText(overview.documentCount, state.fileCount, overview.estimatedBytes, isEstimate = true)
    }
}

/** Such as `12 documents · 3 fichiers · environ 4,2 Mo`. */
@Composable
internal fun countText(
    documentCount: Int,
    fileCount: Int,
    bytes: Long,
    isEstimate: Boolean,
): String {
    val size = formatSize(bytes)
    return listOfNotNull(
        pluralStringResource(R.plurals.export_documents, documentCount, documentCount),
        if (fileCount > 1) pluralStringResource(R.plurals.export_files, fileCount, fileCount) else null,
        if (isEstimate) stringResource(R.string.export_estimated_size, size) else size,
    ).joinToString(" · ")
}

@Composable
private fun ExportDialogs(
    dialog: ExportDialog,
    viewModel: ExportViewModel,
) {
    when (dialog) {
        is ExportDialog.Unread -> {
            UnreadDialog(dialog.count, viewModel::start, viewModel::dismissDialog)
        }

        ExportDialog.Empty -> {
            RefusalDialog(
                message = stringResource(R.string.export_empty_message),
                onDismiss = viewModel::dismissDialog,
                title = stringResource(R.string.export_empty_title),
            )
        }

        is ExportDialog.NamePreset -> {
            NameDialog(
                title = stringResource(R.string.export_preset_name_title),
                initialName = "",
                error = dialog.error?.let { stringResource(it.message) },
                onConfirm = viewModel::savePreset,
                onDismiss = viewModel::dismissDialog,
            )
        }
    }
}

@Composable
private fun UnreadDialog(
    count: Int,
    onStart: (waitForOcr: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val unread = pluralStringResource(R.plurals.export_unread, count, count)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_unread_title)) },
        text = {
            Text(
                text = "$unread ${stringResource(R.string.export_unread_message)}",
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = { TextButton({ onStart(true) }) { Text(stringResource(R.string.export_wait)) } },
        dismissButton = { TextButton({ onStart(false) }) { Text(stringResource(R.string.export_anyway)) } },
    )
}
