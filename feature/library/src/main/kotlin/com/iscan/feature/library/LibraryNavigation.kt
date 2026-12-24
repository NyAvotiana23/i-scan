package com.iscan.feature.library

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

fun NavGraphBuilder.libraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    onCategories: () -> Unit,
) {
    composable<LibraryRoute> { LibraryScreen(onScan, onDocument, onCategories) }
}

@Serializable
data object LibraryRoute
