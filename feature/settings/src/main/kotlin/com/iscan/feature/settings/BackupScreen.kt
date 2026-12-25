package com.iscan.feature.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.BackupState
import com.iscan.core.model.BackupSummary
import com.iscan.core.model.isRestoreResult
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.DeleteDialog
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.formatDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val ZIP_TYPE = "application/zip"

/** Some file managers do not know the type of a ZIP. The content is checked anyway. */
private val READABLE_TYPES = arrayOf(ZIP_TYPE, "application/x-zip-compressed", "application/octet-stream")

/** TalkBack says how the request goes on, without a move of the finger. */
private val ANNOUNCED = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

@Composable
internal fun BackupScreen(
    onBack: () -> Unit,
    viewModel: BackupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_backup), onBack) }) { padding ->
        Column(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val current = state) {
                is BackupState.Saving -> {
                    Progress(stringResource(R.string.settings_backup_saving), current.progress, viewModel::cancel)
                }

                is BackupState.Checking -> {
                    Progress(stringResource(R.string.settings_backup_checking), current.progress, viewModel::cancel)
                }

                is BackupState.Ready -> {
                    ReadyToRestore(current.summary, viewModel)
                }

                is BackupState.Saved -> {
                    SavedResult(current.summary, viewModel::dismiss)
                }

                is BackupState.Failed, BackupState.Restored, BackupState.Idle -> {
                    Choices(viewModel)
                }
            }
        }
    }
    // [RestoreResult] shows the others, on any screen.
    (state as? BackupState.Failed)?.takeUnless { it.isRestoreResult }?.let {
        RefusalDialog(stringResource(backupErrorText(it.error)), viewModel::dismiss)
    }
}

/** Says how a restoration ended. To be placed above the screens: the application has just started again. */
@Composable
fun RestoreResult() {
    val viewModel: BackupViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (!state.isRestoreResult) return
    when (val result = state) {
        is BackupState.Failed -> {
            RefusalDialog(stringResource(backupErrorText(result.error)), viewModel::dismiss)
        }

        else -> {
            RefusalDialog(
                message = stringResource(R.string.settings_backup_restored),
                onDismiss = viewModel::dismiss,
                title = stringResource(R.string.settings_backup_restored_title),
            )
        }
    }
}

@Composable
private fun Choices(viewModel: BackupViewModel) {
    val hasPendingScans by viewModel.hasPendingScans.collectAsStateWithLifecycle()
    var hasNoPicker by rememberSaveable { mutableStateOf(false) }
    val target =
        rememberLauncherForActivityResult(CreateDocument(ZIP_TYPE)) { uri: Uri? ->
            uri?.let { viewModel.save(it.toString()) }
        }
    val source =
        rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? -> uri?.let { viewModel.check(it.toString()) } }
    val open = { launch: () -> Unit ->
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            hasNoPicker = true
        }
    }
    val name = stringResource(R.string.settings_backup_file_name, LocalDate.now().toString())
    SectionTitle(stringResource(R.string.settings_backup_save_title))
    HelpText(stringResource(R.string.settings_backup_save_help))
    Text(stringResource(R.string.settings_backup_clear_text))
    if (hasPendingScans) Text(stringResource(R.string.settings_backup_pending_scans))
    Button(onClick = { open { target.launch(name) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.settings_backup_save))
    }
    SectionTitle(stringResource(R.string.settings_backup_restore_title), Modifier.padding(top = 16.dp))
    HelpText(stringResource(R.string.settings_backup_restore_help))
    OutlinedButton(
        onClick = { open { source.launch(READABLE_TYPES) } },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(R.string.settings_backup_choose))
    }
    if (hasNoPicker) {
        RefusalDialog(stringResource(R.string.settings_backup_no_picker), onDismiss = { hasNoPicker = false })
    }
}

@Composable
private fun Progress(
    title: String,
    progress: Float,
    onCancel: () -> Unit,
) {
    SectionTitle(title, ANNOUNCED)
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    HelpText(stringResource(R.string.settings_backup_background))
    OutlinedButton(onCancel, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.settings_backup_cancel))
    }
}

/** The file is valid: says what it holds, then asks before replacing anything. */
@Composable
private fun ReadyToRestore(
    summary: BackupSummary,
    viewModel: BackupViewModel,
) {
    val isRestoring by viewModel.isRestoring.collectAsStateWithLifecycle()
    val replaced by viewModel.documentCount.collectAsStateWithLifecycle()
    var isAsking by rememberSaveable { mutableStateOf(false) }
    SectionTitle(stringResource(R.string.settings_backup_ready), ANNOUNCED)
    Summary(summary)
    Button(
        onClick = { isAsking = true },
        enabled = !isRestoring && replaced != null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(if (isRestoring) R.string.settings_backup_restarting else R.string.settings_backup_restore))
    }
    OutlinedButton(viewModel::cancel, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !isRestoring) {
        Text(stringResource(R.string.settings_backup_cancel))
    }
    if (isAsking) {
        DeleteDialog(
            title = stringResource(R.string.settings_backup_confirm_title),
            message =
                stringResource(
                    R.string.settings_backup_confirm_message,
                    documentsText(replaced ?: 0),
                    documentsText(summary.documentCount),
                ),
            onConfirm = {
                isAsking = false
                viewModel.restore()
            },
            onDismiss = { isAsking = false },
            confirmLabel = stringResource(R.string.settings_backup_replace),
        )
    }
}

@Composable
private fun SavedResult(
    summary: BackupSummary,
    onDismiss: () -> Unit,
) {
    Text(stringResource(R.string.settings_backup_saved), ANNOUNCED)
    Summary(summary)
    Text(stringResource(R.string.settings_backup_clear_text))
    Button(onDismiss, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.settings_backup_done))
    }
}

@Composable
private fun Summary(summary: BackupSummary) {
    val date = Instant.ofEpochMilli(summary.createdAtMillis).atZone(ZoneId.systemDefault())
    Text(
        stringResource(
            R.string.settings_backup_summary,
            formatDate(date),
            documentsText(summary.documentCount),
            pluralStringResource(R.plurals.settings_backup_images, summary.imageCount, summary.imageCount),
        ),
    )
    if (summary.missingImageCount > 0) {
        val count = summary.missingImageCount
        Text(pluralStringResource(R.plurals.settings_backup_missing, count, count))
    }
}

@Composable
private fun documentsText(count: Int) = pluralStringResource(R.plurals.settings_backup_documents, count, count)
