package com.iscan.feature.export

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportState
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.RefusalDialog
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import com.iscan.core.ui.R as UiR

private val EXPORT_TIME =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT).withLocale(Locale.FRENCH)

@Composable
internal fun ExportDoneScreen(
    done: ExportState.Done,
    run: ExportRunViewModel,
    onBack: () -> Unit,
) {
    val result = done.result
    val saving by run.saving.collectAsStateWithLifecycle()
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    var isCopied by rememberSaveable { mutableStateOf(false) }
    val finish = {
        // After an earlier export, the choices take the place of its result.
        if (!run.isEarlier(result)) onBack()
        run.dismiss()
    }
    val leave = { if (done.isDelivered) finish() else isLeaving = true }
    val save = { destination: ExportDestination ->
        isCopied = false
        run.save(destination)
    }

    BackHandler(onBack = leave)
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.export_title), leave) },
        bottomBar = {
            DoneActions(
                result = result,
                onCopied = { isCopied = true },
                onSave = save.takeIf { saving != SaveState.Saving },
                onFinish = leave,
            )
        },
    ) { padding ->
        DoneContent(result, statusText(saving, isCopied, done.isSaveInterrupted), Modifier.padding(padding))
    }
    if (isLeaving) {
        DeleteDialog(
            title = stringResource(R.string.export_leave_title),
            message = stringResource(R.string.export_leave_message),
            onConfirm = finish,
            onDismiss = { isLeaving = false },
            confirmLabel = stringResource(R.string.export_leave),
        )
    }
}

/** The last thing that happened, read aloud by TalkBack. */
@Composable
private fun statusText(
    saving: SaveState,
    isCopied: Boolean,
    isInterrupted: Boolean,
): String? =
    when {
        saving is SaveState.Failed -> stringResource(saving.error.message)
        saving == SaveState.Saving -> stringResource(R.string.export_saving)
        isCopied -> stringResource(R.string.export_prompt_copied)
        saving == SaveState.Saved -> stringResource(R.string.export_saved)
        isInterrupted -> stringResource(R.string.export_save_interrupted)
        else -> null
    }

@Composable
private fun DoneContent(
    result: ExportResult,
    status: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ui_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Text(
            text = stringResource(R.string.export_done_title),
            modifier =
                Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
            style = MaterialTheme.typography.titleLarge,
        )
        // The result may be the one of an earlier export.
        CenteredText("${stringResource(result.content.title)} · ${EXPORT_TIME.format(result.exportedAt)}")
        CenteredText(countText(result.documentCount, result.files.size, result.totalBytes, isEstimate = false))
        Text(
            text = status.orEmpty(),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        result.files.forEach { CenteredHelp(it.name) }
    }
}

@Composable
private fun CenteredText(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

@Composable
private fun DoneActions(
    result: ExportResult,
    onCopied: () -> Unit,
    /** Null while the files are being saved. */
    onSave: ((ExportDestination) -> Unit)?,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    BottomActions {
        PrimaryAction(
            text = stringResource(R.string.export_copy_prompt),
            icon = UiR.drawable.ui_content_copy,
            onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, result.prompt)))
                    onCopied()
                }
            },
        )
        SaveAction(result, onSave)
        SecondaryAction(
            text = stringResource(R.string.export_share_files),
            icon = R.drawable.export_share,
            onClick = { context.startActivity(context.shareIntent(result)) },
        )
        TextButton(onFinish, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.export_finish))
        }
    }
}

/** One file is saved under a name the user can change; several lots go to a folder. */
@Composable
private fun SaveAction(
    result: ExportResult,
    onSave: ((ExportDestination) -> Unit)?,
) {
    var hasNoPicker by rememberSaveable { mutableStateOf(false) }
    val document =
        rememberLauncherForActivityResult(CreateDocument(result.content.mimeType)) { uri: Uri? ->
            uri?.let { onSave?.invoke(ExportDestination.Document(it.toString())) }
        }
    val folder =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri: Uri? ->
            uri?.let { onSave?.invoke(ExportDestination.Folder(it.toString())) }
        }
    SecondaryAction(
        text = stringResource(R.string.export_save_files),
        icon = R.drawable.export_save,
        enabled = onSave != null,
        onClick = {
            try {
                result.files.singleOrNull()?.let { document.launch(it.name) } ?: folder.launch(null)
            } catch (_: ActivityNotFoundException) {
                // Some phones have no file picker: the user is told to share instead.
                hasNoPicker = true
            }
        },
    )
    if (hasNoPicker) RefusalDialog(stringResource(R.string.export_no_picker), onDismiss = { hasNoPicker = false })
}
