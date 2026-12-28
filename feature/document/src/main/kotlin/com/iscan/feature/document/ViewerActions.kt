package com.iscan.feature.document

import androidx.compose.runtime.Composable

/** What the viewer asks for, and what surrounds it. */
internal data class ViewerActions(
    val onBack: () -> Unit,
    val onCorrect: () -> Unit,
    val onAddFace: () -> Unit,
    val menu: @Composable (currentPartId: Long) -> Unit,
)
