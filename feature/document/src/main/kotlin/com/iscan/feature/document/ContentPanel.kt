package com.iscan.feature.document

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldValues
import com.iscan.core.model.ImageContent
import com.iscan.core.model.LineRef
import com.iscan.core.model.OcrStatus
import com.iscan.core.ui.DocumentTags
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.documentLabel
import com.iscan.core.ui.R as UiR

internal val PANEL_PADDING = 16.dp

internal class ContentActions(
    val correct: (Correction) -> Unit,
    val edit: (EditTarget) -> Unit,
    val toggle: (LineRef) -> Unit,
)

/** What the panel shows about the image on screen. */
internal data class PanelState(
    val content: DocumentContent,
    val partId: Long,
    val image: ImageContent,
    val lines: ImageLines,
    val isCorrecting: Boolean,
    val isBook: Boolean,
    val unfinished: EditTarget?,
) {
    val sheet: FieldSheet?
        get() = content.sheetOf(partId)

    val textTarget: EditTarget.Text
        get() {
            val images =
                content.parts
                    .firstOrNull { it.partId == partId }
                    ?.images
                    .orEmpty()
            return EditTarget.Text(partId, images.indexOfFirst { it.imageId == image.imageId })
        }
}

/** Values, codes and text of the image on screen, to read or to correct. */
@Composable
internal fun ContentPanel(
    state: PanelState,
    actions: ContentActions,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
        state.unfinished?.let { target ->
            item(key = "unfinished") { UnfinishedNotice { actions.edit(target) } }
        }
        // A book has them over its list of pages.
        if (!state.isBook) {
            item(key = "tags") { DocumentTags(state.content.documentId, Modifier.padding(horizontal = PANEL_PADDING)) }
        }
        item(key = "status") { ReadingStatus(state.image) }
        state.sheet?.let { sheet -> fieldItems(state, sheet, actions) }
        items(state.image.codes) { code -> CodeRow(code) }
        item(key = "divider") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        textItems(state, actions)
    }
}

private fun LazyListScope.fieldItems(
    state: PanelState,
    sheet: FieldSheet,
    actions: ContentActions,
) {
    val canAddCompany = state.isBook || sheet.companies.isEmpty()
    val company = FieldValues(FieldRef.Company, customName = null, values = sheet.companies)
    val shown = (listOf(company) + sheet.fields + sheet.freeFields)
    if (!state.isCorrecting && shown.all { it.values.isEmpty() }) {
        item(key = "no-field") { HelpText(stringResource(R.string.document_no_field), Modifier.padding(PANEL_PADDING)) }
    }
    items(shown.filter { state.isCorrecting || it.values.isNotEmpty() }) { field ->
        val canAdd = state.isCorrecting && (field.field != FieldRef.Company || canAddCompany)
        val add = { actions.edit(EditTarget.NewValue(state.partId, field.field)) }
        FieldSection(field, state.isCorrecting, actions, onAdd = add.takeIf { canAdd })
    }
    if (state.isCorrecting) {
        item(key = "add-free") { AddFreeField { actions.edit(EditTarget.NewFreeField(state.partId)) } }
        if (sheet.removed.isNotEmpty()) {
            item(key = "removed") {
                SectionTitle(
                    text = stringResource(R.string.document_removed_values),
                    modifier = Modifier.padding(horizontal = PANEL_PADDING, vertical = 8.dp),
                )
            }
            items(sheet.removed) { removed ->
                RemovedRow(removed, fieldTitle(removed.field, sheet)) {
                    actions.correct(Correction.Restore(removed.id))
                }
            }
        }
    }
}

@Composable
private fun AddFreeField(onAdd: () -> Unit) {
    TextButton(onAdd, Modifier.padding(horizontal = 4.dp).heightIn(min = 48.dp)) {
        Icon(painterResource(UiR.drawable.ui_add), contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.document_add_free_field))
    }
}

/** Typing interrupted by a closed application, or left without saving. */
@Composable
internal fun UnfinishedNotice(
    modifier: Modifier = Modifier,
    onResume: () -> Unit,
) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier.padding(start = PANEL_PADDING, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.document_unfinished), Modifier.weight(1f).padding(vertical = 8.dp))
            TextButton(onResume, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.document_resume)) }
        }
    }
}

/** Says why there is no text yet. Silent once the image has been read. */
@Composable
private fun ReadingStatus(image: ImageContent) {
    if (image.status == OcrStatus.DONE) return
    val isWaiting = image.isWaiting
    Column(
        modifier =
            Modifier
                .padding(horizontal = PANEL_PADDING, vertical = 8.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isWaiting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(
                text = documentLabel(null, image.status),
                color = with(MaterialTheme.colorScheme) { if (image.status == OcrStatus.ERROR) error else onSurface },
            )
        }
        if (!isWaiting) HelpText(stringResource(R.string.document_no_text_help))
    }
}

internal val ImageContent.isWaiting: Boolean
    get() = status == OcrStatus.PENDING || status == OcrStatus.RUNNING
