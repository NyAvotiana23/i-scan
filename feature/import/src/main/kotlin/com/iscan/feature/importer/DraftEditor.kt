package com.iscan.feature.importer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.DocumentDraft
import com.iscan.core.importer.ImportPreview
import com.iscan.core.importer.SourcePage
import com.iscan.core.model.Category
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.ReorderableList
import com.iscan.core.ui.R as UiR

/** Reorders, removes or separates the images of one document. */
@Composable
internal fun DraftEditor(
    document: DocumentDraft,
    number: Int,
    category: Category,
    onEdit: ((ImportPreview) -> ImportPreview) -> Unit,
    onDone: () -> Unit,
) {
    // Keys must follow a page when it moves, so they come from the first order seen.
    val keys = remember(document.id) { mutableMapOf<SourcePage, Long>() }
    document.pages.filter { it !in keys }.forEach { keys[it] = keys.size.toLong() }

    BackHandler(onBack = onDone)
    Scaffold(
        topBar = {
            BackTopBar(
                title = stringResource(R.string.import_document, number),
                onBack = onDone,
                subtitle = partCount(document.pages.size, category),
            )
        },
        bottomBar = { BottomActions { PrimaryAction(stringResource(R.string.import_done), onDone) } },
    ) { padding ->
        ReorderableList(
            items = document.pages,
            key = keys::getValue,
            name = { pageName(it) },
            onReorder = { order ->
                val byKey = document.pages.associateBy(keys::getValue)
                onEdit { it.reorderPages(document.id, order.mapNotNull(byKey::get)) }
            },
            modifier = Modifier.padding(padding),
        ) { page, rowModifier, handle ->
            PageRow(page, rowModifier) {
                val index = document.pages.indexOf(page)
                PageMenu(
                    page = page,
                    onSplit = if (index > 0) ({ onEdit { it.split(document.id, index) } }) else null,
                    onRemove = { onEdit { it.removePage(page) } },
                )
                handle()
            }
        }
    }
}

@Composable
private fun PageRow(
    page: SourcePage,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    Row(
        modifier =
            modifier
                .semantics(mergeDescendants = true) {}
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .heightIn(min = 80.dp)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PageThumbnail(page, Modifier.size(THUMBNAIL_SIZE))
            Text(pageName(page), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
        actions()
    }
}

@Composable
private fun PageMenu(
    page: SourcePage,
    onSplit: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ActionIcon(
            icon = UiR.drawable.ui_more_vert,
            description = stringResource(R.string.import_page_options, pageName(page)),
            onClick = { isOpen = true },
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (onSplit != null) {
                MenuItem(stringResource(R.string.import_split_here)) {
                    isOpen = false
                    onSplit()
                }
            }
            MenuItem(stringResource(R.string.import_remove)) {
                isOpen = false
                onRemove()
            }
        }
    }
}
