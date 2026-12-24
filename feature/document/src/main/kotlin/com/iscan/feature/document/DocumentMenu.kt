package com.iscan.feature.document

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import com.iscan.core.ui.R as UiR

internal sealed interface MenuAction {
    class Scan(
        val start: (DocumentScans) -> Unit,
    ) : MenuAction

    class Ask(
        val dialog: DocumentDialog,
    ) : MenuAction

    data object Reorder : MenuAction

    data object ChangeLabel : MenuAction
}

/** Actions used less often than correcting. [currentPartId] is the face or page on screen, if any. */
@Composable
internal fun DocumentMenu(
    document: Document,
    currentPartId: Long?,
    onAction: (MenuAction) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    val choose = { action: MenuAction ->
        isOpen = false
        onAction(action)
    }
    Box {
        ActionIcon(UiR.drawable.ui_more_vert, stringResource(UiR.string.ui_more_options), { isOpen = true })
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (currentPartId != null) PartItems(document, currentPartId, choose)
            if (document.isBook) {
                MenuItem(UiR.drawable.ui_label, stringResource(R.string.document_label_title)) {
                    choose(MenuAction.ChangeLabel)
                }
            }
            if (document.parts.size > 1) {
                val label = if (document.isBook) R.string.document_reorder_pages else R.string.document_reorder_faces
                MenuItem(UiR.drawable.ui_swap_vert, stringResource(label)) { choose(MenuAction.Reorder) }
            }
            MenuItem(UiR.drawable.ui_drive_file_move, stringResource(UiR.string.ui_change_category)) {
                choose(MenuAction.Ask(DocumentDialog(DocumentDialog.Kind.MOVE)))
            }
            HorizontalDivider()
            if (currentPartId != null && document.parts.size > 1) {
                val label = if (document.isBook) R.string.document_delete_page else R.string.document_delete_face
                MenuItem(UiR.drawable.ui_remove, stringResource(label)) {
                    choose(MenuAction.Ask(DocumentDialog(DocumentDialog.Kind.DELETE_PART, currentPartId)))
                }
            }
            MenuItem(UiR.drawable.ui_delete, stringResource(R.string.document_delete)) {
                choose(MenuAction.Ask(DocumentDialog(DocumentDialog.Kind.DELETE)))
            }
        }
    }
}

/** Scans that change the face or page on screen, or add one. */
@Composable
private fun PartItems(
    document: Document,
    partId: Long,
    onChoose: (MenuAction) -> Unit,
) {
    val redo = if (document.isBook) R.string.document_redo_page else R.string.document_redo_face
    MenuItem(UiR.drawable.ui_refresh, stringResource(redo)) {
        onChoose(MenuAction.Scan { it.replacePart(partId) })
    }
    MenuItem(UiR.drawable.ui_add_photo_alternate, stringResource(R.string.document_add_image)) {
        onChoose(MenuAction.Scan { it.addImage(partId) })
    }
    if (!document.isBook && document.scanLimit > 0) {
        MenuItem(UiR.drawable.ui_document_scanner, stringResource(R.string.document_add_face)) {
            onChoose(MenuAction.Scan { it.addParts(document.id) })
        }
    }
    HorizontalDivider()
}

@Composable
internal fun MenuItem(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}
