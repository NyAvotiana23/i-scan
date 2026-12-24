package com.iscan.feature.category

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.Organization
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RadioRow
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.R as UiR

/** The only questions asked for a new category. */
@Composable
internal fun BasicFields(
    state: CategoryEditState,
    onRename: (String) -> Unit,
    onEdit: ((CategoryForm) -> CategoryForm) -> Unit,
) {
    val form = state.form
    FormTextField(
        value = form.name,
        label = stringResource(R.string.category_name),
        onChange = onRename,
        help = stringResource(R.string.category_name_example).takeIf { state.category == null },
        error = state.errorOf(CategoryField.NAME),
        capitalization = KeyboardCapitalization.Sentences,
    )
    OrganizationChoice(state, onEdit)
    if (form.organization == Organization.FACES) {
        Stepper(
            title = stringResource(R.string.category_max_faces),
            help = stringResource(R.string.category_max_faces_help),
            value = form.maxFaces,
            range = CategoryRules.MAX_FACES_RANGE,
            onChange = { value -> onEdit { it.copy(maxFaces = value) } },
        )
    }
    if (state.category != null) {
        SwitchRow(
            title = stringResource(R.string.category_visible),
            help = stringResource(R.string.category_visible_help),
            isChecked = form.isVisible,
            onChange = { value -> onEdit { it.copy(isVisible = value) } },
        )
    }
}

@Composable
private fun OrganizationChoice(
    state: CategoryEditState,
    onEdit: ((CategoryForm) -> CategoryForm) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        SectionTitle(stringResource(R.string.category_organization))
        RadioRow(
            title = stringResource(R.string.category_organization_faces),
            help = stringResource(R.string.category_organization_faces_help),
            isSelected = state.form.organization == Organization.FACES,
            onSelect = { onEdit { it.copy(organization = Organization.FACES) } },
            enabled = !state.isFrozen,
        )
        RadioRow(
            title = stringResource(R.string.category_organization_pages),
            help = stringResource(R.string.category_organization_pages_help),
            isSelected = state.form.organization == Organization.PAGES,
            onSelect = { onEdit { it.copy(organization = Organization.PAGES) } },
            enabled = !state.isFrozen,
        )
        if (state.isFrozen) FrozenNotice()
    }
}

@Composable
private fun FrozenNotice() {
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(UiR.drawable.ui_lock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HelpText(stringResource(R.string.category_frozen), Modifier.weight(1f).padding(start = 12.dp))
    }
}

@Composable
internal fun FormTextField(
    value: String,
    label: String,
    onChange: (String) -> Unit,
    help: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    val supporting = error ?: help
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        supportingText = supporting?.let { { Text(it) } },
        isError = error != null,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = ImeAction.Next),
        singleLine = true,
    )
}
