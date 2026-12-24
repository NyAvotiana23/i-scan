package com.iscan.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.storageErrorText
import com.iscan.core.ui.R as UiR

/** Tells what became of the scans whose saving was interrupted. Nothing is shown when all went well. */
@Composable
internal fun InterruptedNotices(viewModel: LibraryViewModel) {
    val interrupted by viewModel.interrupted.collectAsStateWithLifecycle()
    var isDiscarding by rememberSaveable { mutableStateOf(false) }
    val pending = interrupted.pending

    if (interrupted.recoveredCount > 0) {
        val count = interrupted.recoveredCount
        Notice(pluralStringResource(R.plurals.library_recovered, count, count)) {
            TextButton(viewModel::dismissRecovered) { Text(stringResource(UiR.string.ui_ok)) }
        }
    }
    if (pending.isEmpty()) return
    val title = pluralStringResource(R.plurals.library_pending, pending.size, pending.size)
    Notice("$title ${stringResource(storageErrorText(pending.first().cause))}") {
        TextButton({ isDiscarding = true }) { Text(stringResource(R.string.library_discard)) }
        TextButton(viewModel::retryInterrupted) { Text(stringResource(UiR.string.ui_retry)) }
    }
    if (isDiscarding) {
        DeleteDialog(
            title = pluralStringResource(R.plurals.library_discard_title, pending.size, pending.size),
            message = stringResource(R.string.library_discard_message),
            confirmLabel = stringResource(R.string.library_discard),
            onConfirm = {
                isDiscarding = false
                viewModel.discardInterrupted()
            },
            onDismiss = { isDiscarding = false },
        )
    }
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
