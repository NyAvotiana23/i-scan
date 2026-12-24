package com.iscan.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.FieldType
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.label
import com.iscan.core.ui.R as UiR

/** Personal fields first: they are the ones that change. */
@Composable
internal fun FieldListScreen(
    onBack: () -> Unit,
    onBuiltIn: (FieldType) -> Unit,
    onCustom: (Long) -> Unit,
    onNew: () -> Unit,
    viewModel: FieldListViewModel = hiltViewModel(),
) {
    val fields by viewModel.fields.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.settings_fields), onBack) },
        bottomBar = {
            BottomActions {
                PrimaryAction(stringResource(R.string.settings_new_field), onNew, icon = UiR.drawable.ui_add)
            }
        },
    ) { padding ->
        when (val custom = fields) {
            null -> LoadingState(Modifier.padding(padding))
            else -> FieldList(custom, onBuiltIn, onCustom, Modifier.padding(padding))
        }
    }
}

@Composable
private fun FieldList(
    custom: List<CustomField>,
    onBuiltIn: (FieldType) -> Unit,
    onCustom: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier) {
        item { ListTitle(stringResource(R.string.settings_custom_fields)) }
        if (custom.isEmpty()) {
            item { HelpText(stringResource(R.string.settings_custom_fields_empty), Modifier.padding(16.dp)) }
        }
        items(custom, key = { it.id }) { field ->
            LinkRow(field.name, describe(field.definition), onClick = { onCustom(field.id) })
        }
        item {
            Column(Modifier.padding(16.dp)) { ReapplySection() }
            HorizontalDivider()
        }
        item { ListTitle(stringResource(R.string.settings_built_in_fields)) }
        items(FieldType.entries) { type ->
            LinkRow(stringResource(type.label), stringResource(type.help), onClick = { onBuiltIn(type) })
        }
    }
}

@Composable
private fun ListTitle(text: String) {
    SectionTitle(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
}

@Composable
private fun describe(definition: CustomFieldDefinition): String =
    when (definition) {
        is CustomFieldDefinition.Keywords -> {
            stringResource(R.string.settings_keywords_summary, definition.keywords.joinToString())
        }

        is CustomFieldDefinition.Expression -> {
            stringResource(R.string.settings_expression_summary, definition.pattern)
        }
    }

internal val FieldType.help: Int
    get() =
        when (this) {
            FieldType.EMAIL -> R.string.settings_help_email
            FieldType.PHONE -> R.string.settings_help_phone
            FieldType.WEBSITE -> R.string.settings_help_website
            FieldType.SIRET -> R.string.settings_help_siret
            FieldType.SIREN -> R.string.settings_help_siren
            FieldType.VAT -> R.string.settings_help_vat
            FieldType.ADDRESS -> R.string.settings_help_address
            FieldType.SOCIAL -> R.string.settings_help_social
        }
