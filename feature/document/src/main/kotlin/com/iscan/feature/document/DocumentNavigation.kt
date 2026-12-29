package com.iscan.feature.document

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable

/** [documentId] is read back from the saved state by [DocumentViewModel]. */
@Serializable
data class DocumentRoute(
    val documentId: Long,
    /** Opens this face or page full screen; going back then leaves the screen. */
    val partId: Long? = null,
)

/** Opens the correction directly; leaving it goes back to the previous screen. */
@Serializable
data class CorrectionRoute(
    val documentId: Long,
    /** Face or page to show first; null for the first one. */
    val partId: Long? = null,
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
    composable<DocumentRoute> { entry ->
        DocumentScreen(onBack, onDeleted, scans, startPart = entry.toRoute<DocumentRoute>().partId)
    }
    composable<CorrectionRoute> { entry ->
        DocumentScreen(onBack, onDeleted, scans, correction = entry.toRoute<CorrectionRoute>())
    }
}
