package com.iscan.feature.document

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.SheetHandle
import com.iscan.core.ui.R as UiR

private const val PREVIEW_LINES = 3

/** What can be done with the chosen lines. */
internal class SelectionActions(
    val onUse: (FieldRef) -> Unit,
    val onNewField: (text: String) -> Unit,
    val onEdit: () -> Unit,
    val onClear: () -> Unit,
    /** Null when the lines can no longer be told apart. */
    val onDelete: (() -> Unit)?,
    val onQuick: (QuickField) -> Unit,
)

/** Replaces the actions of the screen while lines are chosen. As high as them, so that the image does not move. */
@Composable
internal fun SelectionBar(
    lines: ImageLines,
    sheet: FieldSheet?,
    actions: SelectionActions,
) {
    var isChoosing by remember { mutableStateOf(false) }
    BottomActions {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIcon(UiR.drawable.ui_close, stringResource(R.string.document_clear_selection), actions.onClear)
            actions.onDelete?.let { ActionIcon(UiR.drawable.ui_delete, stringResource(R.string.document_delete_lines), it) }
            OutlinedButton(
                onClick = actions.onEdit,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text(stringResource(R.string.document_correct)) }
            Box(Modifier.weight(1f)) {
                PrimaryAction(stringResource(R.string.document_use_as), { isChoosing = true })
            }
        }
    }
    if (isChoosing) {
        FieldPicker(
            text = lines.selectedText,
            sheet = sheet,
            onUse = {
                isChoosing = false
                actions.onUse(it)
            },
            onNewField = {
                isChoosing = false
                actions.onNewField(lines.selectedText)
            },
            onQuick = {
                isChoosing = false
                actions.onQuick(it)
            },
            onDismiss = { isChoosing = false },
        )
    }
}

/** The company comes first: it is what needs a correction most often. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldPicker(
    text: String,
    sheet: FieldSheet?,
    onUse: (FieldRef) -> Unit,
    onNewField: () -> Unit,
    onQuick: (QuickField) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(
                    text = stringResource(R.string.document_use_as_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = PREVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // The logo beside the text is not read: the user says which one it was.
            FlowRow(
                modifier = Modifier.padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickField.entries.forEach { quick ->
                    AssistChip(onClick = { onQuick(quick) }, label = { Text(stringResource(quick.label)) })
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val fields = listOf(FieldRef.Company) + sheet?.run { fields + freeFields }.orEmpty().map { it.field }
            fields.forEach { field -> FieldChoice(fieldTitle(field, sheet)) { onUse(field) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            FieldChoice(stringResource(R.string.document_add_free_field), onNewField)
        }
    }
}

@Composable
private fun FieldChoice(
    name: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(name, style = MaterialTheme.typography.bodyLarge) }
}
