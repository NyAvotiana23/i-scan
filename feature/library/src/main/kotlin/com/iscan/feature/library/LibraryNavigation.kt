package com.iscan.feature.library

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

fun NavGraphBuilder.libraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    onImport: () -> Unit,
    onCategories: () -> Unit,
    onSettings: () -> Unit,
) {
    composable<LibraryRoute> { LibraryScreen(onScan, onDocument, onImport, onCategories, onSettings) }
}

@Serializable
data object LibraryRoute
