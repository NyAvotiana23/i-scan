package com.iscan.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.model.BatchId
import com.iscan.core.model.DocumentError
import com.iscan.core.ui.documentErrorMessage
import com.iscan.core.ui.R as UiR

private const val RECOVERED_KEY = "recovered"

/** Tells what became of the scans whose saving was interrupted. Nothing is shown when all went well. */
internal fun LazyListScope.interruptedNotices(
    interrupted: InterruptedScans,
    onDismissRecovered: () -> Unit,
    onRetry: (BatchId) -> Unit,
    onDiscard: (BatchId) -> Unit,
) {
    val count = interrupted.recoveredCount
    if (count > 0) {
        item(key = RECOVERED_KEY) {
            Notice(pluralStringResource(R.plurals.library_recovered, count, count)) {
                TextButton(onDismissRecovered) { Text(stringResource(UiR.string.ui_ok)) }
            }
        }
    }
    itemsIndexed(interrupted.pending, key = { _, scan -> scan.batchId.value }) { index, scan ->
        val total = interrupted.pending.size
        val title =
            if (total == 1) {
                stringResource(R.string.library_pending)
            } else {
                stringResource(R.string.library_pending_of, index + 1, total)
            }
        Notice("$title ${pendingReason(scan.cause)}") {
            TextButton({ onDiscard(scan.batchId) }) { Text(stringResource(UiR.string.ui_discard)) }
            TextButton({ onRetry(scan.batchId) }) { Text(stringResource(UiR.string.ui_retry)) }
        }
    }
}

/** First key of the list when there is a notice. */
internal val InterruptedScans.firstKey: String?
    get() = if (recoveredCount > 0) RECOVERED_KEY else pending.firstOrNull()?.batchId?.value

/** The usual advice for these errors, such as going back to the list, makes no sense here. */
@Composable
private fun pendingReason(cause: DocumentError): String =
    when (cause) {
        DocumentError.NotFound -> stringResource(R.string.library_pending_document_missing)
        DocumentError.CategoryNotFound -> stringResource(R.string.library_pending_category_missing)
        else -> documentErrorMessage(cause)
    }

@Composable
private fun Notice(
    text: String,
    actions: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
            Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
        }
    }
}
