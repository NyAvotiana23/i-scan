package com.iscan.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.label
import com.iscan.core.ui.R as UiR

/** The rule of a built-in field is fixed: only its categories can be chosen. */
@Composable
internal fun BuiltInFieldScreen(
    onBack: () -> Unit,
    viewModel: FieldCategoriesViewModel = hiltViewModel(),
) {
    val type = viewModel.type ?: return
    Scaffold(topBar = { BackTopBar(stringResource(type.label), onBack) }) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HelpText(stringResource(type.help))
            FieldCategories(viewModel)
        }
    }
}

@Composable
internal fun FieldCategories(viewModel: FieldCategoriesViewModel = hiltViewModel()) {
    val switches by viewModel.switches.collectAsStateWithLifecycle()
    val failure by viewModel.failure.collectAsStateWithLifecycle()
    StorageDialog(failure, viewModel::dismissFailure)
    Column {
        SectionTitle(stringResource(R.string.settings_field_categories))
        HelpText(stringResource(R.string.settings_field_categories_help))
        switches.forEach { switch -> CategoryRow(switch) { viewModel.setEnabled(switch.categoryId, it) } }
        if (switches.any { !it.isEnabled }) {
            TextButton(viewModel::restore, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(UiR.string.ui_restore))
            }
        }
    }
}

@Composable
private fun CategoryRow(
    switch: CategorySwitch,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(switch.isEnabled, role = Role.Switch, onValueChange = onChange)
                .heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(switch.name, Modifier.weight(1f))
        Switch(checked = switch.isEnabled, onCheckedChange = null)
    }
}
