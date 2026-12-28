package com.iscan.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.iscan.core.model.SearchScope
import com.iscan.core.ui.TagChoice
import com.iscan.core.ui.TagSheet
import com.iscan.core.ui.R as UiR

/** Tags and categories: they add up, and « Tous » leaves them all. */
@Composable
internal fun LibraryFilters(
    state: LibraryState,
    filters: LibraryQuery,
) {
    var isChoosingTags by rememberSaveable { mutableStateOf(false) }
    FilterRow {
        item(key = "all") {
            Filter(stringResource(R.string.library_filter_all), !state.isFiltered, onClick = filters::showAll)
        }
        if (state.tags.all.isNotEmpty()) {
            item(key = "tags") { TagFilterChip(state.tags) { isChoosingTags = true } }
        }
        items(state.filters, key = { it.id }) { category ->
            val isSelected = state.filter == category.id
            // A second tap leaves the category, and keeps the tags.
            Filter(category.settings.name, isSelected) { filters.filterBy(category.id.takeUnless { isSelected }) }
        }
    }
    if (isChoosingTags) {
        TagSheet(
            title = stringResource(R.string.library_filter_tags),
            help = stringResource(R.string.library_filter_tags_help),
            choice =
                TagChoice(
                    tags = state.tags.all,
                    stateOf = { ToggleableState(it in state.tags.chosen) },
                    onToggle = filters::toggleTag,
                ),
            onDismiss = { isChoosingTags = false },
        )
    }
}

@Composable
private fun TagFilterChip(
    tags: TagFilter,
    onClick: () -> Unit,
) {
    val chosen = tags.all.filter { it.id in tags.chosen }.joinToString { it.name }
    FilterChip(
        selected = chosen.isNotEmpty(),
        onClick = onClick,
        label = { Text(chosen.ifEmpty { stringResource(UiR.string.ui_tags) }) },
        leadingIcon = { Icon(painterResource(UiR.drawable.ui_label), contentDescription = null) },
        trailingIcon = { Icon(painterResource(UiR.drawable.ui_expand_more), contentDescription = null) },
    )
}

/** Where to search what is typed above. */
@Composable
internal fun ScopeFilters(
    selected: SearchScope,
    onSelect: (SearchScope) -> Unit,
) {
    FilterRow {
        items(SearchScope.entries) { scope ->
            Filter(stringResource(scope.title), selected == scope) { onSelect(scope) }
        }
    }
}

private val SearchScope.title: Int
    get() =
        when (this) {
            SearchScope.EVERYTHING -> R.string.library_scope_everything
            SearchScope.COMPANY -> R.string.library_scope_company
            SearchScope.CONTACT -> R.string.library_scope_contact
            SearchScope.TEXT -> R.string.library_scope_text
        }

@Composable
private fun FilterRow(content: LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun Filter(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(selected = isSelected, onClick = onClick, label = { Text(text) })
}
