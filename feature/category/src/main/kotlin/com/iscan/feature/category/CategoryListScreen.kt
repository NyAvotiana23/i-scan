package com.iscan.feature.category

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Category
import com.iscan.core.model.Organization
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.ReorderableList
import com.iscan.core.ui.drawable
import com.iscan.core.ui.R as UiR

@Composable
internal fun CategoryListScreen(
    onBack: () -> Unit,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    viewModel: CategoryListViewModel = hiltViewModel(),
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val refusal by viewModel.refusal.collectAsStateWithLifecycle()
    refusal?.let { RefusalDialog(categoryErrorMessage(it, emptyList()), viewModel::dismissRefusal) }
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.category_list_title), onBack) },
        bottomBar = {
            BottomActions {
                PrimaryAction(stringResource(UiR.string.ui_new_category), onNewCategory, icon = UiR.drawable.ui_add)
            }
        },
    ) { padding ->
        when (val current = categories) {
            null -> {
                LoadingState(Modifier.padding(padding))
            }

            // Never empty: the provided categories cannot be deleted.
            else -> {
                ReorderableList(
                    items = current,
                    key = { it.id },
                    name = { it.settings.name },
                    onReorder = viewModel::reorder,
                    modifier = Modifier.padding(padding),
                    resetKey = refusal,
                ) { category, rowModifier, handle ->
                    CategoryRow(category, { onCategory(category.id) }, rowModifier, handle)
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    category: Category,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    handle: @Composable () -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .clickable(
                    onClickLabel = stringResource(R.string.category_edit),
                    role = Role.Button,
                    onClick = onClick,
                ).heightIn(min = 72.dp)
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(category.settings.icon.drawable),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f)) {
            Text(category.settings.name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = summary(category),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        handle()
    }
}

@Composable
private fun summary(category: Category): String {
    val settings = category.settings
    val structure =
        when (settings.organization) {
            Organization.FACES -> pluralStringResource(R.plurals.category_faces, settings.maxFaces, settings.maxFaces)
            Organization.PAGES -> stringResource(R.string.category_pages)
        }
    val count = pluralStringResource(R.plurals.category_documents, category.documentCount, category.documentCount)
    val hidden = if (category.isHidden) stringResource(R.string.category_hidden) else null
    return listOfNotNull(structure, count, hidden).joinToString(" · ")
}
