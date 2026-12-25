package com.iscan.feature.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.ExportPreset
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.R as UiR

/** Renames and deletes presets. They are created and started from the export screen. */
@Composable
internal fun PresetListScreen(
    onBack: () -> Unit,
    viewModel: PresetListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    Scaffold(topBar = { BackTopBar(stringResource(R.string.export_presets_title), onBack) }) { padding ->
        val current = state
        when {
            current == null -> {
                LoadingState(Modifier.padding(padding))
            }

            current.presets.isEmpty() -> {
                MessageState(
                    icon = R.drawable.export_bookmark,
                    title = stringResource(R.string.export_presets_empty_title),
                    message = stringResource(R.string.export_presets_empty_message),
                    modifier = Modifier.padding(padding),
                )
            }

            else -> {
                LazyColumn(Modifier.padding(padding)) {
                    items(current.presets, key = { it.id }) { preset ->
                        PresetRow(preset, presetSummary(preset.options, current.categories), viewModel::open)
                    }
                }
            }
        }
    }
    dialog?.let { PresetDialogs(it, viewModel) }
}

@Composable
private fun PresetRow(
    preset: ExportPreset,
    summary: String,
    onOpen: (PresetDialog) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.export_bookmark),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(preset.name, style = MaterialTheme.typography.titleMedium)
            HelpText(summary)
        }
        OptionsMenu(
            description = stringResource(R.string.export_options_of, preset.name),
            actions =
                listOf(
                    MenuAction(stringResource(R.string.export_rename)) { onOpen(PresetDialog.Rename(preset)) },
                    MenuAction(stringResource(UiR.string.ui_delete)) { onOpen(PresetDialog.Delete(preset)) },
                ),
        )
    }
}

@Composable
private fun PresetDialogs(
    dialog: PresetDialog,
    viewModel: PresetListViewModel,
) {
    when (dialog) {
        is PresetDialog.Rename -> {
            NameDialog(
                title = stringResource(R.string.export_rename_title),
                initialName = dialog.preset.name,
                error = dialog.error?.let { stringResource(it.message) },
                onConfirm = { viewModel.rename(dialog.preset, it) },
                onDismiss = viewModel::dismiss,
            )
        }

        is PresetDialog.Delete -> {
            if (dialog.error == null) {
                DeleteDialog(
                    title = stringResource(R.string.export_delete_title, dialog.preset.name),
                    message = stringResource(R.string.export_preset_delete_message),
                    onConfirm = { viewModel.delete(dialog.preset) },
                    onDismiss = viewModel::dismiss,
                )
            } else {
                RefusalDialog(stringResource(dialog.error.message), viewModel::dismiss)
            }
        }
    }
}
