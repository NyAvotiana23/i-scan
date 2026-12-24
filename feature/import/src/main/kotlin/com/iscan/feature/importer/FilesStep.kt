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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.FailedFile
import com.iscan.core.model.Category
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.CategoryGrid
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.R as UiR

@Composable
internal fun LoadingStep(onBack: () -> Unit) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.import_title), onBack) }) { padding ->
        LoadingState(Modifier.padding(padding))
    }
}

@Composable
internal fun FilesStep(
    onPhotos: () -> Unit,
    onFiles: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.import_title), onBack) },
        bottomBar = {
            BottomActions {
                OutlinedButton(onFiles, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.import_choose_files), textAlign = TextAlign.Center)
                }
                PrimaryAction(
                    text = stringResource(R.string.import_choose_photos),
                    onClick = onPhotos,
                    icon = UiR.drawable.ui_add_photo_alternate,
                )
            }
        },
    ) { padding ->
        MessageState(
            icon = UiR.drawable.ui_image,
            title = stringResource(R.string.import_files_title),
            message = stringResource(R.string.import_files_message),
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
internal fun ReadingStep(
    done: Int,
    total: Int,
    onBack: () -> Unit,
) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.import_title), onBack) }) { padding ->
        ProgressContent(
            title = stringResource(R.string.import_reading),
            detail = pluralStringResource(R.plurals.import_reading_count, total, done, total),
            progress = done.toFloat() / total,
            modifier = Modifier.padding(padding),
        )
    }
}

/** [progress] goes from 0 to 1. */
@Composable
internal fun ProgressContent(
    title: String,
    detail: String,
    progress: Float,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text(detail, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (note != null) HelpText(note)
    }
}

@Composable
internal fun NothingReadableStep(
    failedFiles: List<FailedFile>,
    onRetry: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.import_nothing_title), onRetry) },
        bottomBar = { BottomActions { PrimaryAction(stringResource(R.string.import_choose_others), onRetry) } },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(failedFiles) { FailedFileRow(it) }
        }
    }
}

@Composable
internal fun CategoryStep(
    categories: List<Category>,
    onCategory: (Category) -> Unit,
    onNewCategory: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.import_category_title), onBack) }) { padding ->
        CategoryGrid(
            categories = categories,
            onCategory = { id -> categories.find { it.id == id }?.let(onCategory) },
            onNewCategory = onNewCategory,
            modifier = Modifier.padding(padding),
        )
    }
}
