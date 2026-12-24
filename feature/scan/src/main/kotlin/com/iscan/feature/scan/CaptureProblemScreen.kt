package com.iscan.feature.scan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ScannerProblem
import com.iscan.core.model.StorageError
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.DiscardScanDialog
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.documentErrorMessage
import com.iscan.core.ui.R as UiR

/** Everything that stops a scan, with what to do next. */
@Composable
internal fun CaptureProblemScreen(
    problem: CaptureState,
    onRetryScan: (ignoreLowSpace: Boolean) -> Unit,
    onRetrySave: () -> Unit,
    onLeave: () -> Unit,
    onDiscard: () -> Unit,
) {
    var isDiscarding by rememberSaveable { mutableStateOf(false) }
    // Images that are not safe on the phone are only given up with the explicit button.
    val canLeave = problem !is CaptureState.NotSaved || problem.canWait
    BackHandler { if (canLeave) onLeave() }
    Scaffold(
        topBar = {
            if (canLeave) BackTopBar(stringResource(R.string.scan_title), onLeave)
        },
        bottomBar = {
            BottomActions {
                ProblemActions(problem, onRetryScan, onRetrySave, onLeave, onDiscard = { isDiscarding = true })
            }
        },
    ) { padding ->
        MessageState(
            icon = if (problem == CaptureState.LowSpace) UiR.drawable.ui_sd_card_alert else UiR.drawable.ui_error,
            title = stringResource(problemTitle(problem)),
            message = problemMessage(problem),
            modifier = Modifier.padding(padding),
        )
    }
    if (isDiscarding) {
        DiscardScanDialog(
            onConfirm = {
                isDiscarding = false
                onDiscard()
            },
            onDismiss = { isDiscarding = false },
        )
    }
}

@Composable
private fun ProblemActions(
    problem: CaptureState,
    onRetryScan: (ignoreLowSpace: Boolean) -> Unit,
    onRetrySave: () -> Unit,
    onLeave: () -> Unit,
    onDiscard: () -> Unit,
) {
    when (problem) {
        is CaptureState.NotSaved -> {
            if (problem.canRetrySaving) {
                PrimaryAction(stringResource(UiR.string.ui_retry), onRetrySave)
            } else {
                PrimaryAction(stringResource(R.string.scan_again), { onRetryScan(false) })
            }
            if (problem.canWait) SecondaryAction(stringResource(R.string.scan_later), onLeave)
            SecondaryAction(stringResource(R.string.scan_discard), onDiscard)
        }

        CaptureState.LowSpace -> {
            PrimaryAction(stringResource(UiR.string.ui_retry), { onRetryScan(false) })
            SecondaryAction(stringResource(R.string.scan_low_space_ignore)) { onRetryScan(true) }
        }

        CaptureState.TargetMissing,
        CaptureState.Unavailable(ScannerProblem.DEVICE_UNSUPPORTED),
        -> {
            PrimaryAction(stringResource(UiR.string.ui_back), onLeave)
        }

        else -> {
            PrimaryAction(stringResource(UiR.string.ui_retry), { onRetryScan(false) })
        }
    }
}

@Composable
private fun SecondaryAction(
    text: String,
    onClick: () -> Unit,
) {
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(text) }
}

/** Trying again with the same images only helps if they are readable and their target still accepts them. */
private val CaptureState.NotSaved.canRetrySaving: Boolean
    get() = error is DocumentError.Storage && error.cause != StorageError.UNREADABLE_IMAGE

private fun problemTitle(problem: CaptureState): Int =
    when (problem) {
        CaptureState.LowSpace -> R.string.scan_low_space_title
        is CaptureState.NotSaved -> R.string.scan_not_saved_title
        else -> R.string.scan_unavailable_title
    }

@Composable
private fun problemMessage(problem: CaptureState): String =
    when (problem) {
        is CaptureState.NotSaved -> documentErrorMessage(problem.error)
        is CaptureState.Unavailable -> stringResource(scannerProblemText(problem.problem))
        CaptureState.LowSpace -> stringResource(R.string.scan_low_space_message)
        else -> stringResource(R.string.scan_target_missing)
    }

private fun scannerProblemText(problem: ScannerProblem): Int =
    when (problem) {
        ScannerProblem.PLAY_SERVICES_MISSING -> R.string.scan_play_services_missing
        ScannerProblem.PLAY_SERVICES_DISABLED -> R.string.scan_play_services_disabled
        ScannerProblem.PLAY_SERVICES_OUTDATED -> R.string.scan_play_services_outdated
        ScannerProblem.NOT_ENOUGH_SPACE -> R.string.scan_download_no_space
        ScannerProblem.DEVICE_UNSUPPORTED -> R.string.scan_device_unsupported
        ScannerProblem.DOWNLOAD_FAILED -> R.string.scan_download_failed
        ScannerProblem.UNKNOWN -> R.string.scan_unknown_problem
    }
