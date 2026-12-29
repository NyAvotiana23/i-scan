package com.iscan.feature.scan

import androidx.annotation.Keep
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** Choice of the category to scan into. */
@Serializable
data object CategoryPanelRoute

/** What the images of a scan become. The constant names are saved: never rename one. */
@Keep
enum class ScanTarget {
    /** One new document, in the category given by the identifier. */
    NEW_DOCUMENT,

    /** More faces or pages at the end of a document. */
    MORE_PARTS,

    /** Another image for a face or page that did not fit in one photo. */
    MORE_IMAGES,

    /** A new scan of a face or page. */
    REPLACE_PART,
}

/**
 * Opens the scanner and saves what it gives back.
 *
 * The target is in the route, so it survives if Android kills the application behind the scanner.
 * Property names are read back from the saved state by [CaptureViewModel].
 */
@Serializable
data class CaptureRoute(
    val target: ScanTarget,
    /** Identifies a category, a document or a part, depending on [target]. */
    val targetId: Long,
)

fun NavGraphBuilder.categoryPanelScreen(
    onBack: () -> Unit,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    onImport: () -> Unit,
) {
    composable<CategoryPanelRoute> { CategoryPanelScreen(onBack, onCategory, onNewCategory, onImport) }
}

/** [onClose] leaves without showing a document, [onFinish] once the user has saved what they wanted. */
fun NavGraphBuilder.captureScreen(
    onClose: () -> Unit,
    onFinish: (documentId: Long) -> Unit,
    onView: (documentId: Long) -> Unit,
    onCorrect: (documentId: Long, partId: Long?) -> Unit,
    onPart: (documentId: Long, partId: Long) -> Unit,
) {
    composable<CaptureRoute> { CaptureScreen(onClose, onFinish, onView, onCorrect, onPart) }
}

/** A document opened from the library, shown like after its scan. */
@Serializable
data class OverviewRoute(
    val documentId: Long,
)

fun NavGraphBuilder.overviewScreen(links: OverviewLinks) {
    composable<OverviewRoute> { OverviewScreen(links) }
}
