package com.iscan.feature.scan

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
    val isPhoto by viewModel.isPhoto.collectAsStateWithLifecycle()
    val links = PanelLinks(onBack, onCategory, onNewCategory, onImport)
    CategoryPanel(categories, links) { ModeChoice(isPhoto, viewModel::setPhoto) }
}

/** The scanner finds the edges by itself; the free photo keeps the whole picture, to crop afterwards. */
@Composable
private fun ModeChoice(
    isPhoto: Boolean,
    onChoose: (Boolean) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        val labels = listOf(R.string.scan_mode_scanner, R.string.scan_mode_photo)
        labels.forEachIndexed { index, label ->
            val value = index == 1
            SegmentedButton(
                selected = isPhoto == value,
                onClick = { onChoose(value) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
            ) { Text(stringResource(label)) }
        }
    }
}

private class PanelLinks(
    val onBack: () -> Unit,
    val onCategory: (Long) -> Unit,
    val onNewCategory: () -> Unit,
    val onImport: () -> Unit,
)

@Composable
private fun CategoryPanel(
    categories: List<Category>?,
    links: PanelLinks,
    header: @Composable () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.scan_choose_title), links.onBack) },
        bottomBar = {
            BottomActions {
                if (categories?.isEmpty() == true) {
                    PrimaryAction(stringResource(UiR.string.ui_new_category), links.onNewCategory)
                }
                TextButton(links.onImport, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.scan_import_existing))
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            header()
            when {
                categories == null -> {
                    LoadingState()
                }

                categories.isEmpty() -> {
                    MessageState(
                        icon = UiR.drawable.ui_category,
                        title = stringResource(R.string.scan_no_category_title),
                        message = stringResource(R.string.scan_no_category_message),
                    )
                }

                else -> {
                    CategoryGrid(categories, links.onCategory, links.onNewCategory)
                }
            }
        }
    }
}
