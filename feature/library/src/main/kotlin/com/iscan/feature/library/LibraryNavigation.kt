package com.iscan.feature.library

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

fun NavGraphBuilder.libraryScreen() {
    composable<LibraryRoute> { LibraryScreen() }
}

@Serializable
data object LibraryRoute
