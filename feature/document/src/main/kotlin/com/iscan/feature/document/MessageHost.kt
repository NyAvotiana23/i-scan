package com.iscan.feature.document

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.withIndex
import com.iscan.core.ui.R as UiR

/** Shows the last message. A saved change can be cancelled from it. */
@Composable
internal fun MessageHost(
    messages: Flow<ContentMessage>,
    onUndo: () -> Unit,
) {
    val host = remember { SnackbarHostState() }
    val undo by rememberUpdatedState(onUndo)
    // The index tells apart two identical messages.
    var last by remember { mutableStateOf<IndexedValue<ContentMessage>?>(null) }
    LaunchedEffect(messages) { messages.withIndex().collect { last = it } }

    val text = last?.value?.text()
    val action = stringResource(UiR.string.ui_cancel).takeIf { last?.value == ContentMessage.Saved }
    LaunchedEffect(last) {
        if (text != null && host.showSnackbar(text, action) == SnackbarResult.ActionPerformed) undo()
    }
    SnackbarHost(host)
}
