package com.iscan.feature.library

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

fun NavGraphBuilder.libraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    /** Exports the given documents, or lets the user choose when the set is empty. */
    onExport: (Set<Long>) -> Unit,
    onCategories: () -> Unit,
    onSettings: () -> Unit,
) {
    composable<LibraryRoute> { LibraryScreen(onScan, onDocument, onExport, onCategories, onSettings) }
}

@Serializable
data object LibraryRoute
