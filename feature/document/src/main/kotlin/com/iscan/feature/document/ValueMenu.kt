package com.iscan.feature.document

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldValue
import com.iscan.core.model.ValueId
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

/** Everything that can be done to one value while correcting. */
@Composable
internal fun ValueMenu(
    value: FieldValue,
    field: FieldRef,
    actions: ContentActions,
) {
    var isOpen by remember { mutableStateOf(false) }
    var isConverting by remember { mutableStateOf(false) }
    val close = { action: () -> Unit ->
        isOpen = false
        action()
    }
    Box {
        ActionIcon(
            icon = UiR.drawable.ui_more_vert,
            description = stringResource(R.string.document_value_options, value.value),
            onClick = { isOpen = true },
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            MenuItem(UiR.drawable.ui_edit, stringResource(R.string.document_correct)) {
                close { actions.edit(EditTarget.Value(value.id, field)) }
            }
            CorrectedValueItems(value) { close { actions.correct(it) } }
            if (field is FieldRef.Free) {
                MenuItem(UiR.drawable.ui_label, stringResource(R.string.document_convert)) {
                    close { isConverting = true }
                }
            }
            MenuItem(UiR.drawable.ui_delete, stringResource(UiR.string.ui_delete)) {
                close { actions.correct(Correction.Remove(value.id)) }
            }
        }
    }
    if (isConverting && field is FieldRef.Free) {
        ConvertDialog(
            name = field.name,
            onConfirm = {
                isConverting = false
                actions.correct(Correction.ConvertField(field.name))
            },
            onDismiss = { isConverting = false },
        )
    }
}

/** « Annuler » goes back one step, « Rétablir » goes back to what was read. */
@Composable
private fun CorrectedValueItems(
    value: FieldValue,
    onCorrect: (Correction) -> Unit,
) {
    val id = value.id as? ValueId.Corrected ?: return
    MenuItem(UiR.drawable.ui_undo, stringResource(R.string.document_undo)) {
        onCorrect(Correction.Undo(CorrectedElement.Value(id)))
    }
    value.original?.let { original ->
        MenuItem(UiR.drawable.ui_refresh, stringResource(R.string.document_restore_value, original)) {
            onCorrect(Correction.Restore(id))
        }
    }
}

@Composable
private fun ConvertDialog(
    name: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.document_convert_title, name)) },
        text = { Text(stringResource(R.string.document_convert_message, name)) },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.document_convert_confirm)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}
