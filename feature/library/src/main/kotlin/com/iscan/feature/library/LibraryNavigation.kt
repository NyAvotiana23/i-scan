package com.iscan.feature.library

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

fun NavGraphBuilder.libraryScreen(
    onScan: () -> Unit,
    onDocument: (Long) -> Unit,
    links: LibraryLinks,
) {
    composable<LibraryRoute> { LibraryScreen(onScan, onDocument, links) }
}

/** Screens opened from the menu of the library. */
class LibraryLinks(
    val onImport: () -> Unit,
    /** Exports the given documents, or lets the user choose when the set is empty. */
    val onExport: (Set<Long>) -> Unit,
    val onCategories: () -> Unit,
    val onTags: () -> Unit,
    val onSettings: () -> Unit,
)

@Serializable
data object LibraryRoute
