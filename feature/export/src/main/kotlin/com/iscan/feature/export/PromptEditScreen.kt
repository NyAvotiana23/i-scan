package com.iscan.feature.export

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.PromptError
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.FormTextField
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.leaveAction
import kotlinx.coroutines.launch
import com.iscan.core.ui.R as UiR

private const val MIN_TEXT_LINES = 8

@Composable
internal fun PromptEditScreen(
    onBack: () -> Unit,
    viewModel: PromptEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onBack)
    val leave = leaveAction(isChanged = state.isChanged, onLeave = onBack)
    val messages = remember { SnackbarHostState() }

    LaunchedEffect(state.isDone) { if (state.isDone) close() }
    Scaffold(
        topBar = {
            val title = if (state.prompt == null) R.string.export_prompt_new else R.string.export_prompt_edit_title
            BackTopBar(if (state.isLoading) "" else stringResource(title), leave) { CopyAction(state.text, messages) }
        },
        snackbarHost = { SnackbarHost(messages) },
        bottomBar = {
            BottomActions(Modifier.imePadding()) {
                PrimaryAction(stringResource(R.string.export_save), viewModel::save, enabled = !state.isLoading)
            }
        },
    ) { padding ->
        val contentModifier = Modifier.padding(padding).consumeWindowInsets(padding)
        if (state.isLoading) LoadingState(contentModifier) else PromptForm(state, viewModel, contentModifier)
    }
    val error = state.error
    if (error != null && error !in FIELD_ERRORS) {
        val dismiss = if (error == PromptError.NOT_FOUND) onBack else viewModel::dismissError
        RefusalDialog(stringResource(error.message), dismiss)
    }
}

@Composable
private fun CopyAction(
    text: String,
    messages: SnackbarHostState,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.export_prompt_copied)
    ActionIcon(
        icon = UiR.drawable.ui_content_copy,
        description = stringResource(R.string.export_copy_prompt),
        onClick = {
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, text)))
                messages.showSnackbar(copied)
            }
        },
        enabled = text.isNotBlank(),
    )
}

/** Shown under their field. */
private val FIELD_ERRORS = setOf(PromptError.NAME_BLANK, PromptError.NAME_TAKEN, PromptError.TEXT_BLANK)

@Composable
private fun PromptForm(
    state: PromptEditState,
    viewModel: PromptEditViewModel,
    modifier: Modifier = Modifier,
) {
    val textError = state.error.takeIf { it == PromptError.TEXT_BLANK }
    val nameError = state.error.takeIf { it in FIELD_ERRORS && it != textError }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FormTextField(
            value = state.name,
            label = stringResource(R.string.export_name),
            onChange = viewModel::rename,
            error = nameError?.let { stringResource(it.message) },
            capitalization = KeyboardCapitalization.Sentences,
        )
        if (state.canRestore) {
            SecondaryAction(
                text = stringResource(R.string.export_prompt_restore),
                onClick = viewModel::restoreOriginal,
                icon = UiR.drawable.ui_refresh,
            )
        }
        OutlinedTextField(
            value = state.text,
            onValueChange = viewModel::write,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.export_prompt_text)) },
            supportingText = textError?.let { { Text(stringResource(it.message)) } },
            isError = textError != null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            minLines = MIN_TEXT_LINES,
        )
    }
}
