package com.iscan.feature.scan

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Category
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.CategoryGrid
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.drawable
import com.iscan.core.ui.R as UiR

@Composable
internal fun CategoryPanelScreen(
    onBack: () -> Unit,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    onImport: () -> Unit,
    viewModel: CategoryPanelViewModel = hiltViewModel(),
) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    CategoryPanel(categories, onBack, onCategory, onNewCategory, onImport)
}

@Composable
private fun CategoryPanel(
    categories: List<Category>?,
    onBack: () -> Unit,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    onImport: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.scan_choose_title), onBack) },
        bottomBar = {
            BottomActions {
                if (categories?.isEmpty() == true) {
                    PrimaryAction(stringResource(UiR.string.ui_new_category), onNewCategory)
                }
                TextButton(onImport, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.scan_import_existing))
                }
            }
        },
    ) { padding ->
        when {
            categories == null -> {
                LoadingState(Modifier.padding(padding))
            }

            categories.isEmpty() -> {
                MessageState(
                    icon = UiR.drawable.ui_category,
                    title = stringResource(R.string.scan_no_category_title),
                    message = stringResource(R.string.scan_no_category_message),
                    modifier = Modifier.padding(padding),
                )
            }

            else -> {
                CategoryGrid(categories, onCategory, onNewCategory, Modifier.padding(padding))
            }
        }
    }
}
