package com.iscan.feature.library

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.R as UiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryTopBar(links: LibraryLinks) {
    var isMenuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(R.string.library_folders_title), Modifier.semantics { heading() }) },
        actions = {
            Box {
                ActionIcon(
                    icon = UiR.drawable.ui_more_vert,
                    description = stringResource(UiR.string.ui_more_options),
                    onClick = { isMenuOpen = true },
                )
                DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    LibraryMenuItem(UiR.drawable.ui_add_photo_alternate, R.string.library_import) {
                        isMenuOpen = false
                        links.onImport()
                    }
                    LibraryMenuItem(UiR.drawable.ui_file_export, R.string.library_export) {
                        isMenuOpen = false
                        links.onExport(emptySet())
                    }
                    LibraryMenuItem(UiR.drawable.ui_category, R.string.library_categories) {
                        isMenuOpen = false
                        links.onCategories()
                    }
                    LibraryMenuItem(UiR.drawable.ui_label, UiR.string.ui_tags) {
                        isMenuOpen = false
                        links.onTags()
                    }
                    LibraryMenuItem(UiR.drawable.ui_settings, R.string.library_settings) {
                        isMenuOpen = false
                        links.onSettings()
                    }
                }
            }
        },
    )
}

@Composable
private fun LibraryMenuItem(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionTopBar(
    count: Int,
    onClose: () -> Unit,
    actions: @Composable () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = pluralStringResource(R.plurals.library_selected, count, count),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                // Smaller than the other titles: four actions share the bar with it.
                style = MaterialTheme.typography.titleMedium,
            )
        },
        navigationIcon = {
            ActionIcon(UiR.drawable.ui_close, stringResource(R.string.library_clear_selection), onClose)
        },
        actions = { actions() },
        colors =
            TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

@Composable
internal fun SelectionAction(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
) = ActionIcon(icon, stringResource(label), onClick)

/** Actions that ask something first. */
@Composable
internal fun SelectionActions(onChoose: (LibraryDialog) -> Unit) {
    SelectionAction(UiR.drawable.ui_label, UiR.string.ui_tags) { onChoose(LibraryDialog.TAGS) }
    SelectionAction(UiR.drawable.ui_drive_file_move, UiR.string.ui_change_category) { onChoose(LibraryDialog.MOVE) }
    SelectionAction(UiR.drawable.ui_delete, UiR.string.ui_delete) { onChoose(LibraryDialog.DELETE) }
}

/** Inside a folder: its name, the way up, and what can be done to it. */
@Composable
internal fun FolderTopBar(
    folders: FolderView,
    onUp: () -> Unit,
    onChoose: (LibraryDialog) -> Unit,
) {
    val folder = folders.currentFolder
    BackTopBar(
        title = folder?.name ?: stringResource(R.string.library_unfiled),
        onBack = onUp,
        subtitle = folder?.parentId?.let { parent -> folders.all.firstOrNull { it.id == parent }?.name },
    ) {
        if (folder != null) {
            ActionIcon(UiR.drawable.ui_edit, stringResource(R.string.library_rename_folder), {
                onChoose(LibraryDialog.RENAME_FOLDER)
            })
            ActionIcon(UiR.drawable.ui_delete, stringResource(R.string.library_delete_folder), {
                onChoose(LibraryDialog.DELETE_FOLDER)
            })
        }
    }
}
