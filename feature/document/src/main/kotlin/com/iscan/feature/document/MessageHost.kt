package com.iscan.feature.document

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.withIndex
import com.iscan.core.ui.R as UiR

/** Shows the last message. A saved change can be cancelled from it. */
@Composable
internal fun MessageHost(models: ContentModels) {
    val host = remember { SnackbarHostState() }
    // The index tells apart two identical messages.
    var last by remember { mutableStateOf<IndexedValue<ContentMessage>?>(null) }
    LaunchedEffect(models) {
        merge(models.content.messages, models.editor.messages).withIndex().collect { last = it }
    }

    val text = last?.value?.text()
    val action = stringResource(UiR.string.ui_cancel).takeIf { last?.value is ContentMessage.Saved }
    LaunchedEffect(last) {
        if (text == null) return@LaunchedEffect
        val saved = last?.value as? ContentMessage.Saved
        // With an action, the default is to stay until it is closed, over the end of the list.
        val duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long
        if (host.showSnackbar(text, action, duration = duration) == SnackbarResult.ActionPerformed) {
            // Only what the message announced, whatever was done since.
            models.content.correct(Correction.Undo(saved?.action))
        }
    }
    SnackbarHost(host)
}
