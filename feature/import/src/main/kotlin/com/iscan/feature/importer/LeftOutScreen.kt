package com.iscan.feature.importer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.DuplicateKind
import com.iscan.core.importer.ImportFile
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.R as UiR

/** Duplicates and removed files, which can come back, then the files that cannot be read. */
@Composable
internal fun LeftOutScreen(
    draft: ImportDraft,
    onRestore: (ImportFile) -> Unit,
    onDone: () -> Unit,
) {
    val leftOut = draft.leftOut
    BackHandler(onBack = onDone)
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.import_left_out_title), onDone) },
        bottomBar = { BottomActions { PrimaryAction(stringResource(R.string.import_done), onDone) } },
    ) { padding ->
        if (leftOut.isEmpty() && draft.failedFiles.isEmpty()) {
            MessageState(
                icon = UiR.drawable.ui_check,
                title = stringResource(R.string.import_left_out_none_title),
                message = stringResource(R.string.import_left_out_none),
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(leftOut, key = { it.uri.value }) { file ->
                    LeftOutRow(file, draft.reasonFor(file), onRestore, Modifier.animateItem())
                }
                if (draft.failedFiles.isNotEmpty()) {
                    item { ListTitle(stringResource(R.string.import_unreadable_title)) }
                    items(draft.failedFiles, key = { it.uri.value }) { FailedFileRow(it) }
                }
            }
        }
    }
}

@Composable
internal fun ListTitle(text: String) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) { SectionTitle(text) }
}

@Composable
private fun LeftOutRow(
    file: ImportFile,
    reason: Int,
    onRestore: (ImportFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PageThumbnail(file.pages.first(), Modifier.size(THUMBNAIL_SIZE))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(file.name, style = MaterialTheme.typography.bodyLarge)
            HelpText(stringResource(reason))
        }
        val description = stringResource(R.string.import_restore_file, file.name)
        TextButton(
            onClick = { onRestore(file) },
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
        ) { Text(stringResource(R.string.import_restore)) }
    }
}

private fun ImportDraft.reasonFor(file: ImportFile): Int {
    val hasPagesLeft = preview?.documents.orEmpty().any { draft -> draft.pages.any { it.file == file } }
    return when {
        hasPagesLeft -> R.string.import_reason_pages
        duplicates[file.uri.value] == DuplicateKind.ALREADY_IMPORTED -> R.string.import_reason_imported
        duplicates[file.uri.value] == DuplicateKind.REPEATED_IN_BATCH -> R.string.import_reason_repeated
        else -> R.string.import_reason_removed
    }
}
