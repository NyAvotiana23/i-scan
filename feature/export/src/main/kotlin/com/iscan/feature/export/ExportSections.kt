package com.iscan.feature.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Category
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportPreset
import com.iscan.core.model.ExportSettings
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RadioRow
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.Stepper
import com.iscan.core.ui.SwitchRow

private const val LOT_STEP = 5

@Composable
internal fun PresetSection(
    choices: ExportChoices,
    onLaunch: (ExportPreset) -> Unit,
) {
    if (choices.presets.isEmpty()) return
    Column {
        SectionTitle(stringResource(R.string.export_section_presets))
        HelpText(stringResource(R.string.export_presets_help))
        choices.presets.forEach { preset ->
            ActionRow(
                title = preset.name,
                help = presetSummary(preset.options, choices.categories),
                clickLabel = stringResource(R.string.export_launch_preset),
                onClick = { onLaunch(preset) },
                icon = R.drawable.export_play_arrow,
            )
        }
    }
}

@Composable
internal fun ScopeSection(
    state: ExportFormState,
    onEdit: ((ExportDraft) -> ExportDraft) -> Unit,
) {
    val draft = state.draft
    val select = { kind: ScopeKind -> onEdit { it.copy(kind = kind) } }
    Column(Modifier.selectableGroup()) {
        SectionTitle(stringResource(R.string.export_section_scope))
        if (state.selection.isNotEmpty()) {
            RadioRow(
                title = stringResource(R.string.export_scope_selection),
                help =
                    pluralStringResource(
                        R.plurals.export_scope_selection_help,
                        state.selection.size,
                        state.selection.size,
                    ),
                isSelected = draft.kind == ScopeKind.SELECTION,
                onSelect = { select(ScopeKind.SELECTION) },
            )
        }
        RadioRow(
            title = stringResource(R.string.export_scope_all),
            help = stringResource(R.string.export_scope_all_help),
            isSelected = draft.kind == ScopeKind.ALL,
            onSelect = { select(ScopeKind.ALL) },
        )
        RadioRow(
            title = stringResource(R.string.export_scope_categories),
            help = stringResource(R.string.export_scope_categories_help),
            isSelected = draft.kind == ScopeKind.CATEGORIES,
            onSelect = { select(ScopeKind.CATEGORIES) },
        )
        if (draft.kind == ScopeKind.CATEGORIES) CategoryChips(state.choices.categories, draft, onEdit)
        RadioRow(
            title = stringResource(R.string.export_scope_period),
            help = stringResource(R.string.export_scope_period_help),
            isSelected = draft.kind == ScopeKind.PERIOD,
            onSelect = { select(ScopeKind.PERIOD) },
        )
        if (draft.kind == ScopeKind.PERIOD) PeriodFields(draft, onEdit)
    }
}

@Composable
private fun CategoryChips(
    categories: List<Category>,
    draft: ExportDraft,
    onEdit: ((ExportDraft) -> ExportDraft) -> Unit,
) {
    FlowRow(
        modifier = Modifier.padding(start = 40.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // A category without documents would add nothing, but a chosen one must stay visible to be removed.
        categories.filter { it.documentCount > 0 || it.id in draft.categoryIds }.forEach { category ->
            val isChosen = category.id in draft.categoryIds
            FilterChip(
                selected = isChosen,
                onClick = { onEdit { it.withCategory(category.id, !isChosen) } },
                label = { Text(category.settings.name) },
            )
        }
    }
}

@Composable
internal fun ContentSection(
    draft: ExportDraft,
    onEdit: ((ExportDraft) -> ExportDraft) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        SectionTitle(stringResource(R.string.export_section_content))
        ExportContent.entries.forEach { content ->
            RadioRow(
                title = stringResource(content.title),
                help = stringResource(content.help),
                isSelected = draft.content == content,
                onSelect = { onEdit { it.copy(content = content) } },
            )
        }
    }
}

@Composable
internal fun OptionSection(
    state: ExportFormState,
    viewModel: ExportViewModel,
    links: ExportLinks,
) {
    val draft = state.draft
    val settings = state.choices.settings
    Column {
        SectionTitle(stringResource(R.string.export_section_options))
        PromptRow(state) { id -> viewModel.edit { it.copy(promptId = id) } }
        if (draft.content != ExportContent.TXT) {
            ActionRow(
                title = stringResource(R.string.export_columns),
                help = columnsText(settings),
                clickLabel = stringResource(R.string.export_change),
                onClick = links.columns,
            )
        }
        if (draft.content.isZip) {
            SwitchRow(
                title = stringResource(R.string.export_split),
                help = stringResource(R.string.export_split_help),
                isChecked = draft.isSplit,
                onChange = { isSplit -> viewModel.edit { it.copy(isSplit = isSplit) } },
            )
        }
        if (draft.content.isZip && draft.isSplit) {
            LotSize(settings.documentsPerLot, viewModel::setDocumentsPerLot)
        }
        SavePresetAction(isAvailable = state.presetOptions != null, onSave = viewModel::askPresetName)
    }
}

@Composable
private fun LotSize(
    value: Int,
    onChange: (Int) -> Unit,
) {
    Column {
        Stepper(
            title = stringResource(R.string.export_per_lot),
            help = stringResource(R.string.export_per_lot_help),
            value = value,
            range = ExportSettings.DOCUMENTS_PER_LOT_RANGE,
            onChange = onChange,
            step = LOT_STEP,
        )
        if (value != ExportSettings.DEFAULT_DOCUMENTS_PER_LOT) {
            TextButton(
                onClick = { onChange(ExportSettings.DEFAULT_DOCUMENTS_PER_LOT) },
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.export_per_lot_restore, ExportSettings.DEFAULT_DOCUMENTS_PER_LOT))
            }
        }
    }
}

@Composable
private fun columnsText(settings: ExportSettings): String {
    val count = settings.columns?.size ?: return stringResource(R.string.export_columns_default)
    return pluralStringResource(R.plurals.export_columns_count, count, count)
}

@Composable
private fun PromptRow(
    state: ExportFormState,
    onSelect: (Long?) -> Unit,
) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    ActionRow(
        title = stringResource(R.string.export_prompt),
        help = state.prompt.name,
        clickLabel = stringResource(R.string.export_change),
        onClick = { isChoosing = true },
    )
    if (isChoosing) {
        val chosen = state.draft.promptId
        PromptPickerDialog(
            title = stringResource(R.string.export_prompt),
            automatic =
                AutomaticPrompt(
                    title = stringResource(R.string.export_prompt_automatic),
                    help = stringResource(R.string.export_prompt_automatic_help),
                    isSelected = chosen == null,
                ),
            prompts = state.choices.prompts.map { it to (it.id == chosen) },
            onSelect = {
                isChoosing = false
                onSelect(it)
            },
            onDismiss = { isChoosing = false },
        )
    }
}

/** Says why a period or a selection cannot become a preset, instead of hiding the action without a word. */
@Composable
private fun SavePresetAction(
    isAvailable: Boolean,
    onSave: () -> Unit,
) {
    if (isAvailable) {
        TextButton(onSave, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.export_save_preset))
        }
    } else {
        HelpText(stringResource(R.string.export_save_preset_unavailable), Modifier.padding(top = 8.dp))
    }
}
