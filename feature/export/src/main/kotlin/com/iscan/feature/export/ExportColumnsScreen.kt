package com.iscan.feature.export

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.ExportColumn
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.ReorderableList

@Composable
internal fun ExportColumnsScreen(
    onBack: () -> Unit,
    viewModel: ExportColumnsViewModel = hiltViewModel(),
) {
    val columns by viewModel.columns.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            BackTopBar(stringResource(R.string.export_columns_title), onBack) {
                TextButton(viewModel::reset) { Text(stringResource(R.string.export_columns_reset)) }
            }
        },
    ) { padding ->
        when (val current = columns) {
            null -> {
                LoadingState(Modifier.padding(padding))
            }

            else -> {
                ReorderableList(
                    items = current,
                    key = { it.key },
                    name = { columnName(it) },
                    onReorder = viewModel::reorder,
                    modifier = Modifier.padding(padding),
                ) { choice, rowModifier, handle ->
                    ColumnRow(choice, { viewModel.toggle(choice) }, rowModifier, handle)
                }
            }
        }
    }
}

@Composable
private fun columnName(choice: ColumnChoice): String =
    when (val column = choice.column) {
        is ExportColumn.Provided -> stringResource(column.title)
        is ExportColumn.Custom -> choice.customName.orEmpty()
    }

@Composable
private fun ColumnRow(
    choice: ColumnChoice,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    handle: @Composable () -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .toggleable(
                    value = choice.isChosen,
                    enabled = !choice.isRequired,
                    role = Role.Checkbox,
                    onValueChange = { onToggle() },
                ).heightIn(min = 56.dp)
                .padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = choice.isChosen, onCheckedChange = null, enabled = !choice.isRequired)
        Column(Modifier.weight(1f)) {
            Text(columnName(choice))
            if (choice.isRequired) HelpText(stringResource(R.string.export_columns_required))
        }
        handle()
    }
}
