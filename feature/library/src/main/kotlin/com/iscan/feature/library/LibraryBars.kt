package com.iscan.feature.library

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Category
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryTopBar(links: LibraryLinks) {
    var isMenuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(R.string.library_title), Modifier.semantics { heading() }) },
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
    onExport: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = pluralStringResource(R.plurals.library_selected, count, count),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        },
        navigationIcon = {
            ActionIcon(UiR.drawable.ui_close, stringResource(R.string.library_clear_selection), onClose)
        },
        actions = {
            ActionIcon(UiR.drawable.ui_file_export, stringResource(R.string.library_export), onExport)
            ActionIcon(UiR.drawable.ui_drive_file_move, stringResource(UiR.string.ui_change_category), onMove)
            ActionIcon(UiR.drawable.ui_delete, stringResource(UiR.string.ui_delete), onDelete)
        },
        colors =
            TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

@Composable
internal fun CategoryFilters(
    categories: List<Category>,
    selected: Long?,
    onSelect: (Long?) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Filter(stringResource(R.string.library_filter_all), selected == null) { onSelect(null) } }
        items(categories, key = { it.id }) { category ->
            Filter(category.settings.name, selected == category.id) { onSelect(category.id) }
        }
    }
}

@Composable
private fun Filter(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(selected = isSelected, onClick = onClick, label = { Text(text) })
}
