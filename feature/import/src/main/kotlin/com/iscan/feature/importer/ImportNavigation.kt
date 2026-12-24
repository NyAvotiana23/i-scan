package com.iscan.feature.importer

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

fun NavGraphBuilder.importScreen(
    onClose: () -> Unit,
    onNewCategory: () -> Unit,
) {
    composable<ImportRoute> { ImportScreen(onClose, onNewCategory) }
}

/** From the choice of the files to the final report. Shows the import in progress when there is one. */
@Serializable
data object ImportRoute
