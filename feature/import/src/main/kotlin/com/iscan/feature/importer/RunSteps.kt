package com.iscan.feature.importer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import com.iscan.core.importer.ImportReport
import com.iscan.core.importer.ImportRun
import com.iscan.core.model.ImportState
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.R as UiR

/** The import goes on when this screen is closed. */
@Composable
internal fun ProgressStep(
    run: ImportRun,
    onStop: () -> Unit,
    onLeave: () -> Unit,
) {
    var isStopping by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.import_title), onLeave) },
        bottomBar = {
            BottomActions {
                OutlinedButton({ isStopping = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.import_stop))
                }
                PrimaryAction(stringResource(R.string.import_leave), onLeave)
            }
        },
    ) { padding ->
        ProgressContent(
            title = stringResource(if (run.isResumed) R.string.import_resumed else R.string.import_running),
            detail =
                pluralStringResource(R.plurals.import_running_count, run.totalImages, run.doneImages, run.totalImages),
            progress = run.doneImages.toFloat() / run.totalImages.coerceAtLeast(1),
            modifier = Modifier.padding(padding),
            note = stringResource(R.string.import_running_note),
        )
    }
    if (isStopping) {
        StopDialog(
            onConfirm = {
                isStopping = false
                onStop()
            },
            onDismiss = { isStopping = false },
        )
    }
}

/** Nothing goes on by itself: the user has to make room first. */
@Composable
internal fun SuspendedStep(
    run: ImportRun,
    onRetry: () -> Unit,
    onStop: () -> Unit,
    onLeave: () -> Unit,
) {
    var isStopping by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.import_title), onLeave) },
        bottomBar = {
            BottomActions {
                OutlinedButton({ isStopping = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.import_stop))
                }
                PrimaryAction(stringResource(R.string.import_retry), onRetry)
            }
        },
    ) { padding ->
        MessageState(
            icon = UiR.drawable.ui_error,
            title = stringResource(R.string.import_suspended_title),
            message =
                stringResource(
                    R.string.import_suspended,
                    pluralStringResource(
                        R.plurals.import_running_count,
                        run.totalImages,
                        run.doneImages,
                        run.totalImages,
                    ),
                ),
            modifier = Modifier.padding(padding),
        )
    }
    if (isStopping) StopDialog(onConfirm = onStop, onDismiss = { isStopping = false })
}

@Composable
private fun StopDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_stop_title)) },
        text = { Text(stringResource(R.string.import_stop_message)) },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.import_stop)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.import_continue)) } },
    )
}

@Composable
internal fun ReportStep(
    run: ImportRun,
    onFinish: () -> Unit,
) {
    val title =
        if (run.state ==
            ImportState.CANCELLED
        ) {
            R.string.import_stopped_title
        } else {
            R.string.import_finished_title
        }
    Scaffold(
        topBar = { BackTopBar(stringResource(title), onFinish) },
        bottomBar = { BottomActions { PrimaryAction(stringResource(R.string.import_finish), onFinish) } },
    ) { padding ->
        val report = run.report
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            item { ReportSummary(report) }
            if (report.failedFiles.isNotEmpty()) {
                item { ListTitle(stringResource(R.string.import_report_failed)) }
                items(report.failedFiles) { FailedFileRow(it) }
            }
            if (report.ignoredFiles.isNotEmpty()) {
                item { ListTitle(stringResource(R.string.import_report_ignored)) }
                items(report.ignoredFiles) { name ->
                    Text(name, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun ReportSummary(report: ImportReport) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val imported = report.importedDocuments
        val ignored = report.ignoredFiles.size
        val failed = report.failedFiles.size
        Text(
            text = pluralStringResource(R.plurals.import_report_imported_count, imported, imported),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(pluralStringResource(R.plurals.import_report_ignored_count, ignored, ignored))
        Text(
            text = pluralStringResource(R.plurals.import_report_failed_count, failed, failed),
            color = with(MaterialTheme.colorScheme) { if (failed > 0) error else onSurface },
        )
    }
}
