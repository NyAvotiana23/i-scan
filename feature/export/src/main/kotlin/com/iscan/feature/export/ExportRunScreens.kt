package com.iscan.feature.export

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportState
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.R as UiR

@Composable
internal fun WaitingScreen(
    state: ExportState.WaitingForOcr,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    ProgressScreen(
        title = stringResource(R.string.export_waiting_title),
        message = pluralStringResource(R.plurals.export_waiting, state.remaining, state.remaining),
        progress = null,
        onCancel = onCancel,
        onBack = onBack,
    )
}

@Composable
internal fun RunningScreen(
    state: ExportState.Running,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    ProgressScreen(
        title = stringResource(R.string.export_running_title),
        message =
            pluralStringResource(
                R.plurals.export_running_images,
                state.imageCount,
                state.imagesDone,
                state.imageCount,
            ),
        progress = if (state.imageCount > 0) state.imagesDone.toFloat() / state.imageCount else null,
        onCancel = onCancel,
        onBack = onBack,
    )
}

/** Leaving the screen does not stop the export. */
@Composable
private fun ProgressScreen(
    title: String,
    message: String,
    /** Null when it cannot be measured. */
    progress: Float?,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.export_title), onBack) },
        bottomBar = { BottomActions { SecondaryAction(stringResource(R.string.export_cancel), onCancel) } },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                modifier =
                    Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                style = MaterialTheme.typography.titleLarge,
            )
            // The text below already says it to TalkBack.
            val bar = Modifier.fillMaxWidth().clearAndSetSemantics { }
            if (progress == null) LinearProgressIndicator(bar) else LinearProgressIndicator({ progress }, bar)
            Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            CenteredHelp(stringResource(R.string.export_running_help))
        }
    }
}

@Composable
internal fun FailedScreen(
    error: ExportError,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.export_title), onDismiss) },
        bottomBar = { BottomActions { PrimaryAction(stringResource(R.string.export_failed_back), onDismiss) } },
    ) { padding ->
        MessageState(
            icon = UiR.drawable.ui_error,
            title = stringResource(R.string.export_failed_title),
            message = stringResource(error.message),
            modifier = Modifier.padding(padding),
        )
    }
}
