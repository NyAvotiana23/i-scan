package com.iscan.feature.document

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/** Both follow the same document as [DocumentViewModel]. */
internal class ContentModels(
    val content: ContentViewModel,
    val editor: EditorViewModel,
)

@Composable
internal fun rememberContentModels(): ContentModels {
    val content: ContentViewModel = hiltViewModel()
    val editor: EditorViewModel = hiltViewModel()
    return remember(content, editor) { ContentModels(content, editor) }
}
