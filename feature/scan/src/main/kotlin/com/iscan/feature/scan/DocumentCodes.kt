package com.iscan.feature.scan

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.DetectedCode
import com.iscan.core.ui.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L
private val webLink = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

/** QR codes and barcodes read on the document, as soon as the reading finds them. Nothing when there is none. */
@Composable
internal fun DocumentCodes(
    documentId: Long,
    modifier: Modifier = Modifier,
    viewModel: CodesViewModel = hiltViewModel(),
) {
    LaunchedEffect(documentId) { viewModel.show(documentId) }
    val codes by viewModel.codes.collectAsStateWithLifecycle()
    if (codes.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.scan_codes))
        codes.forEach { CodeLine(it) }
    }
}

@Composable
private fun CodeLine(code: DetectedCode) {
    val context = LocalContext.current
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(Modifier.weight(1f)) {
            Text(code.content, style = MaterialTheme.typography.bodyLarge)
        }
        if (webLink.matches(code.content)) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, code.content.toUri().normalizeScheme())
                    // No browser: the text stays there to be copied.
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.scan_open_code)) }
        }
    }
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class CodesViewModel
    @Inject
    constructor(
        contents: ContentRepository,
    ) : ViewModel() {
        private val documentId = MutableStateFlow<Long?>(null)

        val codes: StateFlow<List<DetectedCode>> =
            documentId
                .filterNotNull()
                .flatMapLatest { contents.observe(it) }
                .map { content ->
                    content
                        ?.parts
                        .orEmpty()
                        .flatMap { it.images }
                        .flatMap { it.codes }
                        .distinct()
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), emptyList())

        fun show(id: Long) {
            documentId.value = id
        }
    }
