package com.iscan.core.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Category

/** Asked before every deletion. */
@Composable
fun DeleteDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = stringResource(R.string.ui_delete),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.ui_cancel)) } },
    )
}

/** Asked before giving up a scan whose images could not be saved. */
@Composable
fun DiscardScanDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    DeleteDialog(
        title = stringResource(R.string.ui_discard_title),
        message = stringResource(R.string.ui_discard_message),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.ui_discard),
    )
}

/** « Back », from the system or from the arrow of a form: asks first when something would be lost. */
@Composable
fun leaveAction(
    isChanged: Boolean,
    onLeave: () -> Unit,
): () -> Unit {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    val ask = { isAsking = true }
    BackHandler(enabled = isChanged, onBack = ask)
    if (isAsking) {
        DeleteDialog(
            title = stringResource(R.string.ui_leave_title),
            message = stringResource(R.string.ui_leave_message),
            onConfirm = {
                isAsking = false
                onLeave()
            },
            onDismiss = { isAsking = false },
            confirmLabel = stringResource(R.string.ui_leave),
        )
    }
    return if (isChanged) ask else onLeave
}

/** Explains why an action was refused. */
@Composable
fun RefusalDialog(
    message: String,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.ui_error_title),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ui_ok)) } },
    )
}

/** Chooses where to move one or several documents. */
@Composable
fun CategoryPickerDialog(
    categories: List<Category>,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_change_category)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.ui_change_category_message), Modifier.padding(bottom = 8.dp))
                categories.forEach { category -> CategoryChoice(category, onSelect) }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.ui_cancel)) } },
    )
}

@Composable
private fun CategoryChoice(
    category: Category,
    onSelect: (Long) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onSelect(category.id) }
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(category.settings.icon.drawable),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = category.settings.name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
