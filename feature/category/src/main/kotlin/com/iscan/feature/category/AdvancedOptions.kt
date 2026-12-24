package com.iscan.feature.category

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.iscan.core.model.CategoryIcon
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.Organization
import com.iscan.core.model.documentCode
import com.iscan.core.ui.FormTextField
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RadioRow
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.Stepper
import com.iscan.core.ui.drawable
import com.iscan.core.ui.label
import com.iscan.core.ui.R as UiR

private const val PAGES_STEP = 5

/** Everything that already has a good value. Closed by default, opened when one of its fields has an error. */
@Composable
internal fun AdvancedOptions(
    state: CategoryEditState,
    onEdit: ((CategoryForm) -> CategoryForm) -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val field = state.error?.field
    LaunchedEffect(field) { if (field == CategoryField.PREFIX || field == CategoryField.FOLDER) isOpen = true }

    AdvancedHeader(isOpen, onToggle = { isOpen = !isOpen })
    if (!isOpen) return
    IconChoice(state.form.icon) { icon -> onEdit { it.copy(icon = icon) } }
    when (state.form.organization) {
        Organization.FACES -> {
            FaceNames(state.form, onEdit)
        }

        Organization.PAGES -> {
            Stepper(
                title = stringResource(R.string.category_pages_per_session),
                help = stringResource(R.string.category_pages_per_session_help),
                value = state.form.pagesPerSession,
                range = CategoryRules.PAGES_PER_SESSION_RANGE,
                step = PAGES_STEP,
                onChange = { value -> onEdit { it.copy(pagesPerSession = value) } },
            )
        }
    }
    QualityChoice(state.form.quality) { quality -> onEdit { it.copy(quality = quality) } }
    Identifiers(state, onEdit)
    TextButton({ onEdit { it.withDefaultOptions() } }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.category_restore_defaults))
    }
}

@Composable
private fun AdvancedHeader(
    isOpen: Boolean,
    onToggle: () -> Unit,
) {
    val action = stringResource(if (isOpen) R.string.category_advanced_hide else R.string.category_advanced_show)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = action, role = Role.Button, onClick = onToggle)
                .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle(stringResource(R.string.category_advanced))
        Icon(
            painter = painterResource(if (isOpen) UiR.drawable.ui_expand_less else UiR.drawable.ui_expand_more),
            contentDescription = null,
        )
    }
}

@Composable
private fun IconChoice(
    selected: CategoryIcon,
    onSelect: (CategoryIcon) -> Unit,
) {
    Column {
        SectionTitle(stringResource(R.string.category_icon))
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryIcon.entries.forEach { icon ->
                FilledIconToggleButton(checked = icon == selected, onCheckedChange = { onSelect(icon) }) {
                    Icon(painterResource(icon.drawable), contentDescription = stringResource(icon.label))
                }
            }
        }
    }
}

@Composable
private fun FaceNames(
    form: CategoryForm,
    onEdit: ((CategoryForm) -> CategoryForm) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.category_face_names))
        HelpText(stringResource(R.string.category_face_names_help))
        repeat(form.maxFaces) { index ->
            FormTextField(
                value = form.faceNames[index],
                label = stringResource(R.string.category_face_name, index + 1),
                onChange = { name -> onEdit { it.withFaceName(index, name) } },
                capitalization = KeyboardCapitalization.Sentences,
            )
        }
    }
}

@Composable
private fun QualityChoice(
    selected: ImageQuality,
    onSelect: (ImageQuality) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        SectionTitle(stringResource(R.string.category_quality))
        ImageQuality.entries.forEach { quality ->
            RadioRow(
                title = stringResource(quality.title),
                help = stringResource(quality.help),
                isSelected = quality == selected,
                onSelect = { onSelect(quality) },
            )
        }
    }
}

@Composable
private fun Identifiers(
    state: CategoryEditState,
    onEdit: ((CategoryForm) -> CategoryForm) -> Unit,
) {
    val form = state.form
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FormTextField(
            value = form.prefix,
            label = stringResource(R.string.category_prefix),
            onChange = { value -> onEdit { it.copy(prefix = value, hasOwnIdentifiers = true) } },
            help = stringResource(R.string.category_prefix_help, documentCode(form.prefix, 1)),
            error = state.errorOf(CategoryField.PREFIX),
            enabled = !state.isFrozen,
        )
        FormTextField(
            value = form.folder,
            label = stringResource(R.string.category_folder),
            onChange = { value -> onEdit { it.copy(folder = value, hasOwnIdentifiers = true) } },
            help = stringResource(R.string.category_folder_help),
            error = state.errorOf(CategoryField.FOLDER),
            enabled = !state.isFrozen,
        )
    }
}

@get:StringRes
private val ImageQuality.title: Int
    get() =
        when (this) {
            ImageQuality.LIGHT -> R.string.category_quality_light
            ImageQuality.STANDARD -> R.string.category_quality_standard
            ImageQuality.MAXIMUM -> R.string.category_quality_maximum
        }

@get:StringRes
private val ImageQuality.help: Int
    get() =
        when (this) {
            ImageQuality.LIGHT -> R.string.category_quality_light_help
            ImageQuality.STANDARD -> R.string.category_quality_standard_help
            ImageQuality.MAXIMUM -> R.string.category_quality_maximum_help
        }
