package com.iscan.feature.document

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** [documentId] is read back from the saved state by [DocumentViewModel]. */
@Serializable
data class DocumentRoute(
    val documentId: Long,
)

/** Opens the correction directly; leaving it goes back to the previous screen. */
@Serializable
data class CorrectionRoute(
    val documentId: Long,
)

/** Scans that the detail screen can ask for. */
data class DocumentScans(
    val addParts: (documentId: Long) -> Unit,
    val addImage: (partId: Long) -> Unit,
    val replacePart: (partId: Long) -> Unit,
)

/** [onDeleted] closes the screen by itself, [onBack] at the request of the user. */
fun NavGraphBuilder.documentScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    scans: DocumentScans,
) {
    composable<DocumentRoute> { DocumentScreen(onBack, onDeleted, scans) }
    composable<CorrectionRoute> { DocumentScreen(onBack, onDeleted, scans, startsCorrecting = true) }
}
