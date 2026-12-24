package com.iscan.feature.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.CategoryError
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.leaveAction

@Composable
internal fun CategoryEditScreen(
    onBack: () -> Unit,
    viewModel: CategoryEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onBack)
    var isDeleting by rememberSaveable { mutableStateOf(false) }
    val isNew = state.category == null

    val leave = leaveAction(isChanged = state.form != state.initial, onLeave = onBack)
    LaunchedEffect(state.isDone) { if (state.isDone) close() }
    Scaffold(
        topBar = {
            val title = if (isNew) R.string.category_new_title else R.string.category_edit_title
            BackTopBar(if (state.isLoading) "" else stringResource(title), leave)
        },
        bottomBar = {
            BottomActions(Modifier.imePadding()) {
                PrimaryAction(
                    text = stringResource(if (isNew) R.string.category_create else R.string.category_save),
                    onClick = viewModel::save,
                    enabled = !state.isLoading,
                )
            }
        },
    ) { padding ->
        val contentModifier = Modifier.padding(padding).consumeWindowInsets(padding)
        if (state.isLoading) {
            LoadingState(contentModifier)
        } else {
            CategoryFormContent(state, viewModel, onDelete = { isDeleting = true }, contentModifier)
        }
    }
    if (isDeleting) {
        DeleteCategoryDialog(state.form.name, viewModel::delete, onDismiss = { isDeleting = false })
    }
    EditRefusal(state, viewModel::dismissError, onBack)
}

@Composable
private fun DeleteCategoryDialog(
    name: String,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    DeleteDialog(
        title = stringResource(R.string.category_delete_title, name),
        message = stringResource(R.string.category_delete_message),
        onConfirm = {
            onDismiss()
            onDelete()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun CategoryFormContent(
    state: CategoryEditState,
    viewModel: CategoryEditViewModel,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        BasicFields(state, onRename = viewModel::rename, onEdit = viewModel::edit)
        AdvancedOptions(state, onEdit = viewModel::edit)
        DeletionSection(state, viewModel, onDelete)
    }
}

/** Says why a category cannot be deleted instead of hiding the action without a word. */
@Composable
private fun DeletionSection(
    state: CategoryEditState,
    viewModel: CategoryEditViewModel,
    onDelete: () -> Unit,
) {
    val category = state.category ?: return
    if (category.isBuiltIn) {
        Text(
            text = stringResource(R.string.category_error_built_in),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        TextButton(
            // The repository refuses to delete a category in use: asking for a confirmation would be misleading.
            onClick = if (category.documentCount > 0) viewModel::delete else onDelete,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.category_delete)) }
    }
}

/** Refusals that do not concern a single field. The others are shown under their field. */
@Composable
private fun EditRefusal(
    state: CategoryEditState,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
) {
    val error = state.error ?: return
    if (error.field != null) return
    RefusalDialog(
        message = categoryErrorMessage(error, state.blockingDocuments),
        onDismiss = { if (error == CategoryError.NotFound) onBack() else onDismiss() },
    )
}
