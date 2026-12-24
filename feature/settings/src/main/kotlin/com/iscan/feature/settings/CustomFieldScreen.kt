package com.iscan.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.CustomFieldError
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.FormTextField
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RadioRow
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.customFieldErrorMessage
import com.iscan.core.ui.leaveAction
import com.iscan.core.ui.R as UiR

@Composable
internal fun CustomFieldScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: CustomFieldViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onSaved)
    LaunchedEffect(state.step) { if (state.step == CustomFieldState.Step.CLOSED) close() }
    val leave = leaveAction(isChanged = state.form != state.initial, onLeave = onBack)
    Scaffold(
        topBar = {
            val title = if (viewModel.isNew) R.string.settings_new_field else R.string.settings_edit_field
            BackTopBar(stringResource(title), leave)
        },
        bottomBar = {
            BottomActions(Modifier.imePadding()) {
                PrimaryAction(stringResource(UiR.string.ui_save), viewModel::save, enabled = !state.isLoading)
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding).consumeWindowInsets(padding)
        if (state.isLoading) LoadingState(modifier) else CustomFieldContent(state, viewModel, modifier)
    }
    if (state.step == CustomFieldState.Step.SAVED) ApplyDialog(viewModel::finish)
    when (val error = state.error) {
        CustomFieldError.NotFound -> RefusalDialog(customFieldErrorMessage(error), onBack)
        is CustomFieldError.Storage -> RefusalDialog(customFieldErrorMessage(error), viewModel::dismissError)
        else -> Unit
    }
}

@Composable
private fun CustomFieldContent(
    state: CustomFieldState,
    viewModel: CustomFieldViewModel,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FormTextField(
            value = state.form.name,
            label = stringResource(R.string.settings_field_name),
            onChange = { viewModel.edit(state.form.copy(name = it)) },
            help = stringResource(R.string.settings_field_name_example),
            error = state.error?.takeIf { it.isAboutName }?.let { customFieldErrorMessage(it) },
            capitalization = KeyboardCapitalization.Sentences,
        )
        RuleChoice(state.form, viewModel::edit)
        RuleField(state, viewModel::edit)
        PreviewSection(viewModel)
        if (!viewModel.isNew) {
            FieldCategories()
            DeleteField(state.form.name, viewModel::delete)
        }
    }
}

@Composable
private fun RuleChoice(
    form: CustomFieldForm,
    onEdit: (CustomFieldForm) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        RadioRow(
            title = stringResource(R.string.settings_simple),
            help = stringResource(R.string.settings_simple_help),
            isSelected = !form.isAdvanced,
            onSelect = { onEdit(form.copy(isAdvanced = false)) },
        )
        RadioRow(
            title = stringResource(R.string.settings_advanced),
            help = stringResource(R.string.settings_advanced_help),
            isSelected = form.isAdvanced,
            onSelect = { onEdit(form.copy(isAdvanced = true)) },
        )
    }
}

@Composable
private fun RuleField(
    state: CustomFieldState,
    onEdit: (CustomFieldForm) -> Unit,
) {
    val form = state.form
    val error =
        state.error?.takeIf { it.isAboutRule }?.let { customFieldErrorMessage(it) }
    if (form.isAdvanced) {
        FormTextField(
            value = form.pattern,
            label = stringResource(R.string.settings_pattern),
            onChange = { onEdit(form.copy(pattern = it)) },
            help = stringResource(R.string.settings_pattern_help),
            error = error,
        )
    } else {
        FormTextField(
            value = form.keywords,
            label = stringResource(R.string.settings_keywords),
            onChange = { onEdit(form.copy(keywords = it)) },
            help = stringResource(R.string.settings_keywords_help),
            error = error,
            capitalization = KeyboardCapitalization.Sentences,
        )
    }
}

@Composable
private fun DeleteField(
    name: String,
    onDelete: () -> Unit,
) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    TextButton(
        onClick = { isAsking = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(stringResource(R.string.settings_delete_field)) }
    if (isAsking) {
        DeleteDialog(
            title = stringResource(R.string.settings_delete_field_title, name),
            message = stringResource(R.string.settings_delete_field_message),
            onConfirm = {
                isAsking = false
                onDelete()
            },
            onDismiss = { isAsking = false },
        )
    }
}

@Composable
private fun ApplyDialog(onAnswer: (applyToDocuments: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(stringResource(R.string.settings_apply_title)) },
        text = { Text(stringResource(R.string.settings_reapply_help)) },
        confirmButton = {
            TextButton({ onAnswer(true) }) { Text(stringResource(R.string.settings_apply_now)) }
        },
        dismissButton = {
            TextButton({ onAnswer(false) }) { Text(stringResource(R.string.settings_apply_later)) }
        },
    )
}
