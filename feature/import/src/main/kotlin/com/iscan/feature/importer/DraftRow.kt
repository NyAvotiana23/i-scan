package com.iscan.feature.importer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.DocumentDraft
import com.iscan.core.importer.SourcePage
import com.iscan.core.model.Category
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

/** Four small images and the count of the others fit on the narrowest phones. */
private const val MAX_THUMBNAILS = 4

internal class DraftActions(
    val onOpen: () -> Unit,
    val onRemove: () -> Unit,
    /** Null for the last document. */
    val onMerge: (() -> Unit)?,
    val canMerge: Boolean,
)

@Composable
internal fun DraftRow(
    document: DocumentDraft,
    number: Int,
    category: Category,
    actions: DraftActions,
    modifier: Modifier = Modifier,
    handle: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClickLabel = stringResource(R.string.import_edit_images), onClick = actions.onOpen)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DraftTexts(document, number, category, Modifier.weight(1f))
            DraftMenu(document, number, category, actions)
            handle()
        }
        DraftImages(document.pages)
    }
}

@Composable
private fun DraftTexts(
    document: DocumentDraft,
    number: Int,
    category: Category,
    modifier: Modifier = Modifier,
) {
    val count = partCount(document.pages.size, category)
    Column(modifier) {
        Text(
            text = "${stringResource(R.string.import_document, number)} · $count",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text =
                document.pages
                    .map { it.file.name }
                    .distinct()
                    .joinToString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
        if (document.isIncomplete) {
            Text(
                text = stringResource(R.string.import_incomplete),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun DraftImages(pages: List<SourcePage>) {
    Row(
        modifier = Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pages.take(MAX_THUMBNAILS).forEach { PageThumbnail(it, Modifier.size(THUMBNAIL_SIZE)) }
        val others = pages.size - MAX_THUMBNAILS
        // The total is already in the title.
        if (others > 0) Text(stringResource(R.string.import_more, others), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DraftMenu(
    document: DocumentDraft,
    number: Int,
    category: Category,
    actions: DraftActions,
) {
    var isOpen by remember { mutableStateOf(false) }
    val close = { action: () -> Unit ->
        isOpen = false
        action()
    }
    Box {
        ActionIcon(
            icon = UiR.drawable.ui_more_vert,
            description = stringResource(R.string.import_document_options, number),
            onClick = { isOpen = true },
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (document.pages.size > 1) {
                MenuItem(stringResource(R.string.import_edit_images)) { close(actions.onOpen) }
            }
            actions.onMerge?.let { merge ->
                val text =
                    if (actions.canMerge) {
                        stringResource(R.string.import_merge_next)
                    } else {
                        stringResource(
                            R.string.import_merge_impossible,
                            partCount(category.settings.maxFaces, category),
                        )
                    }
                MenuItem(text, enabled = actions.canMerge) { close(merge) }
            }
            MenuItem(stringResource(R.string.import_remove)) { close(actions.onRemove) }
        }
    }
}

@Composable
internal fun MenuItem(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    DropdownMenuItem(text = { Text(text) }, onClick = onClick, enabled = enabled)
}
