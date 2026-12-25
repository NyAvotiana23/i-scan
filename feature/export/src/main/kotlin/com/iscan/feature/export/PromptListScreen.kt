package com.iscan.feature.export

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Prompt
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.drawable
import com.iscan.core.ui.R as UiR

@Composable
internal fun PromptListScreen(
    onBack: () -> Unit,
    onNew: () -> Unit,
    onEdit: (Prompt) -> Unit,
    onDuplicate: (Prompt) -> Unit,
    viewModel: PromptListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    error?.let { RefusalDialog(stringResource(it.message), viewModel::dismissError) }
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.export_prompts_title), onBack) },
        bottomBar = {
            BottomActions {
                PrimaryAction(stringResource(R.string.export_prompt_new), onNew, icon = UiR.drawable.ui_add)
            }
        },
    ) { padding ->
        // Never empty: the provided prompt cannot be deleted.
        when (val current = state) {
            null -> {
                LoadingState(Modifier.padding(padding))
            }

            else -> {
                Column(
                    Modifier
                        .padding(padding)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    current.prompts.forEach { PromptRow(it, current, viewModel, onEdit, onDuplicate) }
                    CategoryPrompts(current, viewModel, Modifier.padding(top = 24.dp))
                }
            }
        }
    }
}

@Composable
private fun PromptRow(
    prompt: Prompt,
    state: PromptListState,
    viewModel: PromptListViewModel,
    onEdit: (Prompt) -> Unit,
    onDuplicate: (Prompt) -> Unit,
) {
    var isDeleting by rememberSaveable(prompt.id) { mutableStateOf(false) }
    val isGeneral = prompt.id == state.defaults.generalId
    val role = if (isGeneral) stringResource(R.string.export_prompt_general) else null
    val setGeneral = MenuAction(stringResource(R.string.export_prompt_set_general)) { viewModel.setGeneral(prompt) }
    val duplicate = MenuAction(stringResource(R.string.export_prompt_duplicate)) { onDuplicate(prompt) }
    val delete = MenuAction(stringResource(UiR.string.ui_delete)) { isDeleting = true }
    ActionRow(
        title = prompt.name,
        help = listOfNotNull(role, promptHelp(prompt)).joinToString(" · "),
        clickLabel = stringResource(R.string.export_change),
        onClick = { onEdit(prompt) },
        trailing = {
            OptionsMenu(
                description = stringResource(R.string.export_options_of, prompt.name),
                actions =
                    listOfNotNull(
                        setGeneral.takeUnless { isGeneral },
                        duplicate,
                        delete.takeUnless { prompt.isBuiltIn },
                    ),
            )
        },
    )
    if (isDeleting) {
        DeleteDialog(
            title = stringResource(R.string.export_delete_title, prompt.name),
            message = stringResource(R.string.export_prompt_delete_message),
            onConfirm = {
                isDeleting = false
                viewModel.delete(prompt)
            },
            onDismiss = { isDeleting = false },
        )
    }
}

@Composable
private fun CategoryPrompts(
    state: PromptListState,
    viewModel: PromptListViewModel,
    modifier: Modifier = Modifier,
) {
    var choosing by rememberSaveable { mutableStateOf<Long?>(null) }
    val general = stringResource(R.string.export_prompt_general)
    Column(modifier) {
        SectionTitle(stringResource(R.string.export_prompt_by_category))
        HelpText(stringResource(R.string.export_prompt_by_category_help))
        state.categories.forEach { category ->
            ActionRow(
                title = category.settings.name,
                help = state.promptOf(category)?.name ?: general,
                clickLabel = stringResource(R.string.export_change),
                onClick = { choosing = category.id },
                icon = category.settings.icon.drawable,
            )
        }
    }
    val category = state.categories.find { it.id == choosing } ?: return
    val chosen = state.promptOf(category)
    PromptPickerDialog(
        title = stringResource(R.string.export_prompt_for, category.settings.name),
        automatic =
            AutomaticPrompt(
                title = general,
                help = state.prompts.first { it.id == state.defaults.generalId }.name,
                isSelected = chosen == null,
            ),
        prompts = state.prompts.map { it to (it == chosen) },
        onSelect = {
            choosing = null
            viewModel.setForCategory(category, it)
        },
        onDismiss = { choosing = null },
    )
}
