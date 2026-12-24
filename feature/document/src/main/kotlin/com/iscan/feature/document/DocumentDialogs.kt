package com.iscan.feature.document

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.Document
import com.iscan.core.ui.CategoryPickerDialog
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.documentErrorMessage

@Composable
internal fun DocumentDialogs(
    state: DocumentState.Content,
    dialog: DocumentDialog?,
    viewModel: DocumentViewModel,
    onDismiss: () -> Unit,
) {
    if (state.refusal != null) {
        RefusalDialog(documentErrorMessage(state.refusal), viewModel::dismissRefusal)
        return
    }
    when (dialog?.kind) {
        DocumentDialog.Kind.MOVE -> {
            CategoryPickerDialog(
                categories = state.moveTargets,
                onSelect = { categoryId ->
                    onDismiss()
                    viewModel.moveTo(categoryId)
                },
                onDismiss = onDismiss,
            )
        }

        DocumentDialog.Kind.DELETE -> {
            DeleteDialog(
                title = stringResource(R.string.document_delete_title),
                message = stringResource(R.string.document_delete_message, state.document.code),
                onConfirm = {
                    onDismiss()
                    viewModel.delete()
                },
                onDismiss = onDismiss,
            )
        }

        DocumentDialog.Kind.DELETE_PART -> {
            DeletePartDialog(state.document, dialog.partId, viewModel::deletePart, onDismiss)
        }

        null -> {}
    }
}

@Composable
private fun DeletePartDialog(
    document: Document,
    partId: Long?,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val part = document.parts.firstOrNull { it.id == partId } ?: return
    DeleteDialog(
        title = stringResource(R.string.document_delete_part_title, document.partName(part)),
        message = stringResource(R.string.document_delete_part_message),
        onConfirm = {
            onDismiss()
            onDelete(part.id)
        },
        onDismiss = onDismiss,
    )
}
