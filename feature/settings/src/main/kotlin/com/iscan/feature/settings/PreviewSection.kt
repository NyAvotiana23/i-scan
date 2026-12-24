package com.iscan.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.DocumentSummary
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RadioRow
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.customFieldErrorMessage
import com.iscan.core.ui.documentLabel
import com.iscan.core.ui.R as UiR

/** Shows at once what the rule finds in a real document. */
@Composable
internal fun PreviewSection(viewModel: CustomFieldViewModel) {
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    val current = preview
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.settings_preview))
        if (current == null) {
            HelpText(stringResource(R.string.settings_preview_no_document))
        } else {
            PreviewResult(current)
            TextButton({ isChoosing = true }, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.settings_preview_change))
            }
        }
    }
    if (isChoosing && current != null) {
        DocumentDialog(
            documents = documents,
            selected = current.document.id,
            onSelect = {
                isChoosing = false
                viewModel.tryOn(it)
            },
            onDismiss = { isChoosing = false },
        )
    }
}

@Composable
private fun PreviewResult(preview: FieldPreview) {
    val error = preview.error
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HelpText(preview.document.title())
            Text(
                text =
                    when {
                        error?.isUnfinished == true -> stringResource(R.string.settings_preview_waiting)
                        error != null -> customFieldErrorMessage(error)
                        preview.values.isEmpty() -> stringResource(R.string.settings_preview_nothing)
                        else -> preview.values.joinToString("\n")
                    },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color =
                    with(MaterialTheme.colorScheme) {
                        if (error != null && !error.isUnfinished) this.error else onSurface
                    },
            )
        }
    }
}

@Composable
private fun DocumentSummary.title(): String = "$code · ${documentLabel(label, ocrStatus)}"

@Composable
private fun DocumentDialog(
    documents: List<DocumentSummary>,
    selected: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_preview_change)) },
        text = {
            LazyColumn(Modifier.selectableGroup()) {
                items(documents, key = { it.id }) { document ->
                    RadioRow(
                        title = documentLabel(document.label, document.ocrStatus),
                        help = document.code,
                        isSelected = document.id == selected,
                        onSelect = { onSelect(document.id) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}
