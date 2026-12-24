package com.iscan.app

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.iscan.feature.category.CategoryEditRoute
import com.iscan.feature.category.CategoryListRoute
import com.iscan.feature.category.categoryEditScreen
import com.iscan.feature.category.categoryListScreen
import com.iscan.feature.document.DocumentRoute
import com.iscan.feature.document.DocumentScans
import com.iscan.feature.document.documentScreen
import com.iscan.feature.importer.ImportRoute
import com.iscan.feature.importer.importScreen
import com.iscan.feature.library.LibraryRoute
import com.iscan.feature.library.libraryScreen
import com.iscan.feature.scan.CaptureRoute
import com.iscan.feature.scan.CategoryPanelRoute
import com.iscan.feature.scan.ScanTarget
import com.iscan.feature.scan.captureScreen
import com.iscan.feature.scan.categoryPanelScreen

@Composable
fun IScanNavHost() {
    val navController = rememberNavController()
    val back = { navController.onTap { popBackStack() } }
    val open = { route: Any -> navController.onTap { navigate(route) } }

    NavHost(navController = navController, startDestination = LibraryRoute) {
        libraryScreen(
            onScan = { open(CategoryPanelRoute) },
            onDocument = { open(DocumentRoute(it)) },
            onImport = { open(ImportRoute) },
            onCategories = { open(CategoryListRoute) },
        )
        scanScreens(navController, back)
        importScreen(
            onClose = { navController.popBackStack<ImportRoute>(inclusive = true) },
            onNewCategory = { open(CategoryEditRoute()) },
        )
        documentScreen(
            onBack = back,
            onDeleted = { navController.popBackStack<DocumentRoute>(inclusive = true) },
            scans =
                DocumentScans(
                    addParts = { navController.scan(ScanTarget.MORE_PARTS, it) },
                    addImage = { navController.scan(ScanTarget.MORE_IMAGES, it) },
                    replacePart = { navController.scan(ScanTarget.REPLACE_PART, it) },
                ),
        )
        categoryListScreen(
            onBack = back,
            onCategory = { open(CategoryEditRoute(it)) },
            onNewCategory = { open(CategoryEditRoute()) },
        )
        categoryEditScreen(onBack = { navController.popBackStack<CategoryEditRoute>(inclusive = true) })
    }
}

private fun NavGraphBuilder.scanScreens(
    navController: NavController,
    onBack: () -> Unit,
) {
    categoryPanelScreen(
        onBack = onBack,
        onCategory = { navController.scan(ScanTarget.NEW_DOCUMENT, it) },
        onNewCategory = { navController.onTap { navigate(CategoryEditRoute()) } },
        // The import has its own choice of category: going back from it must lead to the library.
        onImport = { navController.onTap { navigate(ImportRoute) { popUpTo<LibraryRoute>() } } },
    )
    // A screen that closes by itself names its route: nothing else can be closed in its place.
    captureScreen(
        onClose = { navController.popBackStack<CaptureRoute>(inclusive = true) },
        onFinish = { documentId -> navController.onTap { finishScan(documentId) } },
        onView = { documentId -> navController.onTap { viewDocument(documentId) } },
    )
}

private fun NavController.scan(
    target: ScanTarget,
    id: Long,
) = onTap { navigate(CaptureRoute(target, id)) }

/** Ignores the taps received while a screen comes or goes: a double tap would navigate twice. */
private fun NavController.onTap(navigate: NavController.() -> Unit) {
    if (currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) navigate()
}

private fun NavController.viewDocument(documentId: Long) =
    navigate(DocumentRoute(documentId)) { popUpTo<LibraryRoute>() }

/** Goes back to the document when the scan was started from its screen, and to the library otherwise. */
private fun NavController.finishScan(documentId: Long) {
    if (!popBackStack(DocumentRoute(documentId), inclusive = false)) {
        popBackStack<LibraryRoute>(inclusive = false)
    }
}
