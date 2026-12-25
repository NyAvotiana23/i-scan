package com.iscan.feature.export

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Prompt
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.FormTextField
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RadioRow
import com.iscan.core.ui.R as UiR

/** A row that leads somewhere: a choice and its current value. */
@Composable
internal fun ActionRow(
    title: String,
    help: String,
    clickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title)
            HelpText(help)
        }
        trailing()
    }
}

internal class MenuAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
internal fun OptionsMenu(
    description: String,
    actions: List<MenuAction>,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ActionIcon(UiR.drawable.ui_more_vert, description, onClick = { isOpen = true })
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    onClick = {
                        isOpen = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/** Help of a centered screen. */
@Composable
internal fun CenteredHelp(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** Secondary action of a screen, as large as the main one. */
@Composable
internal fun SecondaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        }
        Text(text)
    }
}

@Composable
internal fun NameDialog(
    title: String,
    initialName: String,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FormTextField(
                    value = name,
                    label = stringResource(R.string.export_name),
                    onChange = { name = it },
                    error = error,
                    capitalization = KeyboardCapitalization.Sentences,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text(stringResource(R.string.export_save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}

/** What stands for null in a list of prompts. */
internal class AutomaticPrompt(
    val title: String,
    val help: String,
    val isSelected: Boolean,
)

/** Chooses a prompt, or null for the automatic one. */
@Composable
internal fun PromptPickerDialog(
    title: String,
    automatic: AutomaticPrompt,
    /** Each prompt, and whether it is the current one. */
    prompts: List<Pair<Prompt, Boolean>>,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RadioRow(automatic.title, automatic.help, automatic.isSelected, onSelect = { onSelect(null) })
                prompts.forEach { (prompt, isSelected) ->
                    RadioRow(prompt.name, promptHelp(prompt), isSelected, onSelect = { onSelect(prompt.id) })
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}
