package com.iscan.feature.document

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.ImageContent
import com.iscan.core.model.TextLine
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.R as UiR

/**
 * Text of the image, line by line: each can be chosen, which is also how TalkBack reaches the lines of the image.
 *
 * Once the user has added or removed lines, the corrected text comes first and the lines are those of the engine.
 */
internal fun LazyListScope.textItems(
    state: PanelState,
    actions: ContentActions,
) {
    val image = state.image
    item(key = "text") { TextHeader(state, actions) }
    if (image.correctedText != null) {
        item(key = "corrected") { CorrectedText(image, isApart = !state.lines.isEditable, actions) }
    }
    if (state.lines.lines.isNotEmpty()) {
        item(key = "lines-help") {
            HelpText(
                text = stringResource(R.string.document_lines_help),
                modifier = Modifier.padding(horizontal = PANEL_PADDING, vertical = 4.dp),
            )
        }
    }
    items(state.lines.lines, key = { "line-${it.block}-${it.line}" }) { line ->
        val isManual = state.lines.refOf(line) in state.lines.manual
        // Deleted by the user: « Annuler » or « Texte d'origine » bring it back.
        if (isManual && line.text.isBlank()) return@items
        LineRow(line, state.lines.isSelected(line), isManual) { state.lines.refOf(line)?.let(actions.toggle) }
    }
    if (!image.isWaiting) {
        item(key = "rerun") {
            PanelButton(R.string.document_rerun_ocr) { actions.correct(Correction.RerunOcr(image.imageId)) }
        }
    }
}

@Composable
private fun TextHeader(
    state: PanelState,
    actions: ContentActions,
) {
    val image = state.image
    val copy = rememberCopy()
    Column {
        Row(Modifier.padding(start = PANEL_PADDING, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val isCorrected = image.correctedText != null
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(
                    stringResource(if (isCorrected) R.string.document_text_corrected else R.string.document_text),
                )
                if (isCorrected) ManualMark()
            }
            if (image.text.isNotBlank()) {
                ActionIcon(
                    icon = UiR.drawable.ui_content_copy,
                    description = stringResource(R.string.document_copy_text),
                    onClick = { copy(image.text) },
                )
            }
        }
        FlowRow {
            if (state.isCorrecting) {
                PanelButton(R.string.document_correct_text) { actions.edit(state.textTarget) }
            }
            PanelButton(R.string.document_add_lines) { actions.edit(EditTarget.NewLines(state.textTarget)) }
        }
    }
}

@Composable
private fun CorrectedText(
    image: ImageContent,
    /** The lines below are not the corrected ones. */
    isApart: Boolean,
    actions: ContentActions,
) {
    Column {
        if (isApart) {
            SelectionContainer(Modifier.padding(horizontal = PANEL_PADDING)) {
                Text(image.text.ifBlank { stringResource(R.string.document_text_empty) })
            }
        }
        if (image.needsReview) {
            Column(Modifier.padding(start = PANEL_PADDING, end = 4.dp)) {
                ReviewNotice(stringResource(R.string.document_text_needs_review)) {
                    actions.correct(Correction.ConfirmText(image.imageId))
                }
            }
        }
        FlowRow {
            PanelButton(R.string.document_undo) {
                actions.correct(Correction.Undo(CorrectedElement.Text(image.imageId)))
            }
            PanelButton(R.string.document_restore_text) {
                actions.correct(Correction.RestoreText(image.imageId))
            }
        }
        if (isApart) {
            SectionTitle(
                text = stringResource(R.string.document_text_original),
                modifier = Modifier.padding(horizontal = PANEL_PADDING, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun PanelButton(
    label: Int,
    onClick: () -> Unit,
) {
    TextButton(onClick, Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) { Text(stringResource(label)) }
}

/** A chosen line has a check mark as well as a color. */
@Composable
private fun LineRow(
    line: TextLine,
    isSelected: Boolean,
    isManual: Boolean,
    onToggle: () -> Unit,
) {
    val background = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(background)
                .toggleable(isSelected, role = Role.Checkbox, onValueChange = { onToggle() })
                .heightIn(min = 48.dp)
                .padding(horizontal = PANEL_PADDING, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = line.text.ifBlank { stringResource(R.string.document_text_empty) },
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (isManual) ManualMark()
        }
        if (isSelected) Icon(painterResource(UiR.drawable.ui_check), contentDescription = null)
    }
}
