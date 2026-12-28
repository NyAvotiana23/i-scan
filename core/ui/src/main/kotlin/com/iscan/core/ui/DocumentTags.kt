package com.iscan.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val SUGGESTIONS = 6
private val CHIP_ICON = 18.dp

/** Tags of a document. A tap opens the choice, so that none is removed by mistake while reading. */
@Composable
fun DocumentTags(
    documentId: Long,
    modifier: Modifier = Modifier,
    viewModel: TagViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tags = state?.tagsOf(documentId).orEmpty()
    TagChips(documentId, modifier, viewModel) { onOpen ->
        tags.forEach { tag ->
            AssistChip(onOpen, label = { Text(tag.name) }, leadingIcon = { ChipIcon(R.drawable.ui_label) })
        }
    }
}

/** Right after a scan: the most used tags are one tap away. */
@Composable
fun TagSuggestions(
    documentId: Long,
    modifier: Modifier = Modifier,
    viewModel: TagViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.ui_tags_optional))
        HelpText(stringResource(R.string.ui_tags_suggestion_help))
        TagChips(documentId, Modifier, viewModel) {
            val assigned = state?.assignments?.get(documentId).orEmpty()
            state?.suggestionsFor(documentId, SUGGESTIONS).orEmpty().forEach { tag ->
                val isSelected = tag.id in assigned
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.toggle(setOf(documentId), tag.id) },
                    label = { Text(tag.name) },
                    leadingIcon = if (isSelected) ({ ChipIcon(R.drawable.ui_check) }) else null,
                )
            }
        }
    }
}

@Composable
private fun TagChips(
    documentId: Long,
    modifier: Modifier,
    viewModel: TagViewModel,
    chips: @Composable (onOpen: () -> Unit) -> Unit,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    FlowRow(modifier.heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chips { isOpen = true }
        AssistChip(
            onClick = { isOpen = true },
            label = { Text(stringResource(R.string.ui_tag_add)) },
            leadingIcon = { ChipIcon(R.drawable.ui_add) },
        )
    }
    if (isOpen) TagPicker(setOf(documentId), { isOpen = false }, viewModel) else TagErrorDialog(viewModel)
}

@Composable
private fun ChipIcon(icon: Int) = Icon(painterResource(icon), contentDescription = null, Modifier.size(CHIP_ICON))
