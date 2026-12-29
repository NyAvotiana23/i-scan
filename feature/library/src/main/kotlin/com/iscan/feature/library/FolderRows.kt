package com.iscan.feature.library

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.iscan.core.ui.R as UiR

/** A folder in the list: a tap opens it. */
@Composable
internal fun FolderRow(
    name: String,
    count: Int,
    onOpen: () -> Unit,
    @DrawableRes icon: Int = R.drawable.library_folder,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = pluralStringResource(R.plurals.library_folder_count, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun NewFolderRow(
    isInside: Boolean,
    onClick: () -> Unit,
) {
    TextButton(onClick, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
        Icon(painterResource(UiR.drawable.ui_add), contentDescription = null)
        Text(
            text = stringResource(if (isInside) R.string.library_new_subfolder else R.string.library_new_folder),
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** To create or rename a folder. */
@Composable
internal fun FolderNameDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.library_folder_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton({ onConfirm(name) }, enabled = name.isNotBlank()) { Text(stringResource(UiR.string.ui_save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}

/** Where to put the chosen documents: a folder at any depth, or none. */
@Composable
internal fun FolderPickerDialog(
    folders: FolderView,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_file_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                folders.tree().forEach { (folder, depth) ->
                    PickerChoice(folder.name, depth) { onSelect(folder.id) }
                }
                PickerChoice(stringResource(R.string.library_unfiled), depth = 0) { onSelect(null) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}

@Composable
private fun PickerChoice(
    name: String,
    depth: Int,
    onClick: () -> Unit,
) {
    Text(
        text = name,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 48.dp)
                .padding(start = (16 * depth).dp, top = 12.dp, bottom = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
    )
}

/** Asked once after the update: the scans made before the folders can go in one, or stay out of any. */
@Composable
internal fun FilingDialog(onAnswer: (name: String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val default = stringResource(R.string.library_filing_default)
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.library_filing_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.library_filing_message))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.library_folder_name)) },
                    placeholder = { Text(default) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton({ onAnswer(name.ifBlank { default }) }) { Text(stringResource(R.string.library_filing_yes)) }
        },
        dismissButton = { TextButton({ onAnswer(null) }) { Text(stringResource(R.string.library_filing_no)) } },
    )
}
