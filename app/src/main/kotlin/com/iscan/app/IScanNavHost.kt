package com.iscan.app

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.iscan.feature.category.CategoryEditRoute
import com.iscan.feature.category.CategoryListRoute
import com.iscan.feature.category.categoryEditScreen
import com.iscan.feature.category.categoryListScreen
import com.iscan.feature.document.CorrectionRoute
import com.iscan.feature.document.DocumentRoute
import com.iscan.feature.document.DocumentScans
import com.iscan.feature.document.documentScreen
import com.iscan.feature.library.LibraryRoute
import com.iscan.feature.library.libraryScreen
import com.iscan.feature.scan.CaptureRoute
import com.iscan.feature.scan.CategoryPanelRoute
import com.iscan.feature.scan.ScanTarget
import com.iscan.feature.scan.captureScreen
import com.iscan.feature.scan.categoryPanelScreen
import com.iscan.feature.settings.SettingsRoute
import com.iscan.feature.settings.settingsScreens

@Composable
fun IScanNavHost() {
    val navController = rememberNavController()
    val back: () -> Unit = { navController.popBackStack() }
    val scan = { target: ScanTarget, id: Long -> navController.navigate(CaptureRoute(target, id)) }

    NavHost(navController = navController, startDestination = LibraryRoute) {
        libraryScreen(
            onScan = { navController.navigate(CategoryPanelRoute) },
            onDocument = { navController.navigate(DocumentRoute(it)) },
            onCategories = { navController.navigate(CategoryListRoute) },
            onSettings = { navController.navigate(SettingsRoute) },
        )
        categoryPanelScreen(
            onBack = back,
            onCategory = { scan(ScanTarget.NEW_DOCUMENT, it) },
            onNewCategory = { navController.navigate(CategoryEditRoute()) },
        )
        captureScreen(
            onClose = back,
            onFinish = { documentId -> navController.finishScan(documentId) },
            onView = { documentId ->
                navController.navigate(DocumentRoute(documentId)) { popUpTo<LibraryRoute>() }
            },
            // The confirmation stays behind: the next scan is one step away.
            onCorrect = { documentId -> navController.navigate(CorrectionRoute(documentId)) },
        )
        documentScreen(
            onBack = back,
            scans =
                DocumentScans(
                    addParts = { scan(ScanTarget.MORE_PARTS, it) },
                    addImage = { scan(ScanTarget.MORE_IMAGES, it) },
                    replacePart = { scan(ScanTarget.REPLACE_PART, it) },
                ),
        )
        categoryListScreen(
            onBack = back,
            onCategory = { navController.navigate(CategoryEditRoute(it)) },
            onNewCategory = { navController.navigate(CategoryEditRoute()) },
        )
        categoryEditScreen(onBack = back)
        settingsScreens(
            navController = navController,
            onCategories = { navController.navigate(CategoryListRoute) },
        )
    }
}

/** Goes back to the document when the scan was started from its screen, and to the library otherwise. */
private fun NavController.finishScan(documentId: Long) {
    if (!popBackStack(DocumentRoute(documentId), inclusive = false)) {
        popBackStack<LibraryRoute>(inclusive = false)
    }
}
