package com.iscan.feature.importer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.GroupingError
import com.iscan.core.importer.WHOLE_PDF
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Organization
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.RadioRow
import kotlinx.serialization.json.Json
import com.iscan.core.ui.R as UiR

private const val MIN_IMAGES = 2

/** Enough for a leaflet. A larger document is made with « tout », or by joining documents in the preview. */
private const val MAX_IMAGE_CHIPS = 8

private val GROUPING_SAVER =
    Saver<Grouping, String>({ Json.encodeToString(it) }, { Json.decodeFromString<Grouping>(it) })

/** Nothing changes before the choice is applied, because it replaces the changes made by hand. */
@Composable
internal fun GroupingDialog(
    draft: ImportDraft,
    settings: CategorySettings,
    onApply: (Grouping, pdfPagesPerDocument: Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    var grouping by rememberSaveable(stateSaver = GROUPING_SAVER) { mutableStateOf(draft.grouping) }
    var pdfPages by rememberSaveable { mutableStateOf(draft.pdfPagesPerDocument) }
    val hasFaces = settings.organization == Organization.FACES
    val hasLongPdf = hasFaces && draft.files.any { it.pageCount > settings.maxFaces }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_grouping_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GroupingOptions(grouping, settings, onSelect = { grouping = it })
                if (hasLongPdf && grouping != Grouping.AllInOneDocument) {
                    HelpText(stringResource(R.string.import_pdf_pages_label), Modifier.padding(top = 8.dp))
                    NumberChips(1..settings.maxFaces, pdfPages, onSelect = { pdfPages = it }) {
                        WholePdfChip(pdfPages == WHOLE_PDF) { pdfPages = WHOLE_PDF }
                    }
                }
                if (draft.isEdited) {
                    Text(
                        text = stringResource(R.string.import_grouping_warning),
                        modifier = Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(grouping, pdfPages) }) { Text(stringResource(R.string.import_apply)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}

@Composable
private fun GroupingOptions(
    selected: Grouping,
    settings: CategorySettings,
    onSelect: (Grouping) -> Unit,
) {
    RadioRow(
        title = stringResource(R.string.import_group_file),
        help = stringResource(R.string.import_group_file_help),
        isSelected = selected == Grouping.OneFilePerDocument,
        onSelect = { onSelect(Grouping.OneFilePerDocument) },
    )
    // Pages follow each other in one document.
    if (settings.organization == Organization.FACES) {
        val count = (selected as? Grouping.ImagesPerDocument)?.count
        RadioRow(
            title = stringResource(R.string.import_group_images),
            help = stringResource(R.string.import_group_images_help),
            isSelected = count != null,
            onSelect = { onSelect(Grouping.ImagesPerDocument(count ?: MIN_IMAGES)) },
        )
        if (count != null) {
            NumberChips(
                MIN_IMAGES..maxOf(settings.maxFaces, MAX_IMAGE_CHIPS),
                count,
                onSelect = { onSelect(Grouping.ImagesPerDocument(it)) },
            )
        }
    }
    RadioRow(
        title = stringResource(R.string.import_group_all),
        help = stringResource(R.string.import_group_all_help),
        isSelected = selected == Grouping.AllInOneDocument,
        onSelect = { onSelect(Grouping.AllInOneDocument) },
    )
}

@Composable
private fun NumberChips(
    range: IntRange,
    selected: Int?,
    onSelect: (Int) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        range.forEach { number ->
            FilterChip(
                selected = number == selected,
                onClick = { onSelect(number) },
                label = { Text(number.toString()) },
                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            )
        }
        extra()
    }
}

@Composable
private fun WholePdfChip(
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    FilterChip(
        selected = isSelected,
        onClick = onSelect,
        label = { Text(stringResource(R.string.import_pdf_whole)) },
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

/** Why there is no preview, with the question to answer when there is one. */
@Composable
internal fun GroupingProblem(
    error: GroupingError,
    onSplit: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (error) {
        is GroupingError.PdfSplitRequired -> {
            SplitQuestion(error, onSplit, modifier)
        }

        // The choices offered stay in the allowed range: only a category changed meanwhile leads here.
        is GroupingError.ImagesPerDocumentOutOfRange, is GroupingError.PdfSplitOutOfRange -> {
            MessageState(
                icon = UiR.drawable.ui_error,
                title = stringResource(R.string.import_grouping_outdated_title),
                message = stringResource(R.string.import_grouping_outdated),
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun SplitQuestion(
    error: GroupingError.PdfSplitRequired,
    onSplit: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val limit = error.allowed.last
        Text(
            text = stringResource(R.string.import_split_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        error.files.forEach { file ->
            Text(pluralStringResource(R.plurals.import_split_file, file.pageCount, file.name, file.pageCount))
        }
        HelpText(pluralStringResource(R.plurals.import_split_message, limit, limit))
        NumberChips(error.allowed, selected = null, onSelect = onSplit) {
            WholePdfChip(isSelected = false) { onSplit(WHOLE_PDF) }
        }
    }
}
