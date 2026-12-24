package com.iscan.feature.document

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.Document
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.CategoryPickerDialog
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.documentErrorMessage
import java.io.Serializable
import com.iscan.core.ui.R as UiR

/** Question asked over the document. [partId] is only set for those about a face or page. */
internal data class DocumentDialog(
    val kind: Kind,
    val partId: Long? = null,
) : Serializable {
    enum class Kind { MOVE, DELETE, DELETE_PART }

    private companion object {
        const val serialVersionUID = 1L
    }
}

/** Actions used less often. [currentPartId] is the face or page on screen, if any. */
@Composable
internal fun DocumentMenu(
    document: Document,
    currentPartId: Long?,
    onReorder: () -> Unit,
    onDialog: (DocumentDialog) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val isBook = document.isBook
    val close = { action: () -> Unit ->
        isOpen = false
        action()
    }
    Box {
        ActionIcon(UiR.drawable.ui_more_vert, stringResource(UiR.string.ui_more_options), { isOpen = true })
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (document.parts.size > 1) {
                val label = if (isBook) R.string.document_reorder_pages else R.string.document_reorder_faces
                MenuItem(UiR.drawable.ui_swap_vert, label) { close(onReorder) }
            }
            MenuItem(UiR.drawable.ui_drive_file_move, UiR.string.ui_change_category) {
                close { onDialog(DocumentDialog(DocumentDialog.Kind.MOVE)) }
            }
            if (currentPartId != null && document.parts.size > 1) {
                val label = if (isBook) R.string.document_delete_page else R.string.document_delete_face
                MenuItem(UiR.drawable.ui_remove, label) {
                    close { onDialog(DocumentDialog(DocumentDialog.Kind.DELETE_PART, currentPartId)) }
                }
            }
            MenuItem(UiR.drawable.ui_delete, R.string.document_delete) {
                close { onDialog(DocumentDialog(DocumentDialog.Kind.DELETE)) }
            }
        }
    }
}

@Composable
private fun MenuItem(
    icon: Int,
    label: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}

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
