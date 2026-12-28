package com.iscan.feature.category

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.Tag
import com.iscan.core.model.tree
import com.iscan.core.model.withDescendants
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.FormTextField
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.TagViewModel
import com.iscan.core.ui.indent
import com.iscan.core.ui.R as UiR

/** Name and parent of a tag. [tag] is null to create one. */
@Composable
internal fun TagDialog(
    tag: Tag?,
    all: List<Tag>,
    viewModel: TagViewModel,
    onDismiss: () -> Unit,
) {
    val nameState = rememberSaveable { mutableStateOf(tag?.name.orEmpty()) }
    val parentState = rememberSaveable { mutableStateOf(tag?.parentId) }
    val form = remember { TagFormState(nameState, parentState) }
    var isDeleting by rememberSaveable { mutableStateOf(false) }
    if (tag != null && isDeleting) {
        DeleteDialog(
            title = stringResource(R.string.tag_delete_title, tag.name),
            message = stringResource(R.string.tag_delete_message),
            onConfirm = {
                viewModel.delete(tag.id)
                onDismiss()
            },
            onDismiss = { isDeleting = false },
        )
        return
    }
    val isTaken = all.any { it.id != tag?.id && it.name.comparable == form.name.comparable }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (tag == null) R.string.tag_new else R.string.tag_edit)) },
        text = { TagForm(tag, all, form, isTaken, onDelete = { isDeleting = true }) },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.save(tag, form)
                    onDismiss()
                },
                enabled = form.name.isNotBlank() && !isTaken,
            ) { Text(stringResource(UiR.string.ui_save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}

private class TagFormState(
    name: MutableState<String>,
    parentId: MutableState<Long?>,
) {
    var name by name
    var parentId by parentId
}

private fun TagViewModel.save(
    tag: Tag?,
    form: TagFormState,
) = if (tag == null) create(form.name, form.parentId) else update(tag.copy(name = form.name, parentId = form.parentId))

private val String.comparable: String
    get() = CategoryRules.comparableName(this)

@Composable
private fun TagForm(
    tag: Tag?,
    all: List<Tag>,
    form: TagFormState,
    isTaken: Boolean,
    onDelete: () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        FormTextField(
            value = form.name,
            label = stringResource(R.string.tag_name),
            onChange = { form.name = it },
            error = if (isTaken) stringResource(UiR.string.ui_tag_name_taken) else null,
            capitalization = KeyboardCapitalization.Sentences,
        )
        // It cannot be put in itself, nor in what it holds.
        val excluded = tag?.let { all.withDescendants(it.id) }.orEmpty()
        val parents = all.tree().filterNot { it.tag.id in excluded }
        if (parents.isNotEmpty()) {
            SectionTitle(stringResource(R.string.tag_parent), Modifier.padding(top = 16.dp))
            ParentRow(stringResource(R.string.tag_no_parent), 0.dp, form.parentId == null) { form.parentId = null }
            parents.forEach { node ->
                ParentRow(node.tag.name, node.indent, form.parentId == node.tag.id) { form.parentId = node.tag.id }
            }
        }
        if (tag != null) {
            TextButton(
                onClick = onDelete,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.tag_delete)) }
        }
    }
}

@Composable
private fun ParentRow(
    name: String,
    indent: Dp,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(isSelected, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 48.dp)
                .padding(start = indent),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(isSelected, onClick = null)
        Text(name, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}
