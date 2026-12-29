package com.iscan.app

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.iscan.feature.category.CategoryEditRoute
import com.iscan.feature.category.CategoryListRoute
import com.iscan.feature.category.TagListRoute
import com.iscan.feature.category.categoryEditScreen
import com.iscan.feature.category.categoryListScreen
import com.iscan.feature.category.tagListScreen
import com.iscan.feature.document.CorrectionRoute
import com.iscan.feature.document.DocumentRoute
import com.iscan.feature.document.DocumentScans
import com.iscan.feature.document.documentScreen
import com.iscan.feature.export.ExportColumnsRoute
import com.iscan.feature.export.ExportRoute
import com.iscan.feature.export.PresetListRoute
import com.iscan.feature.export.PromptListRoute
import com.iscan.feature.export.exportScreens
import com.iscan.feature.importer.ImportRoute
import com.iscan.feature.importer.importScreen
import com.iscan.feature.library.LibraryLinks
import com.iscan.feature.library.LibraryRoute
import com.iscan.feature.library.libraryScreen
import com.iscan.feature.scan.CaptureRoute
import com.iscan.feature.scan.CategoryPanelRoute
import com.iscan.feature.scan.OverviewLinks
import com.iscan.feature.scan.OverviewRoute
import com.iscan.feature.scan.ScanTarget
import com.iscan.feature.scan.captureScreen
import com.iscan.feature.scan.categoryPanelScreen
import com.iscan.feature.scan.overviewScreen
import com.iscan.feature.settings.CustomFieldRoute
import com.iscan.feature.settings.LicenseFiles
import com.iscan.feature.settings.RestoreResult
import com.iscan.feature.settings.SettingsLinks
import com.iscan.feature.settings.SettingsRoute
import com.iscan.feature.settings.settingsScreens

@Composable
fun IScanNavHost() {
    val navController = rememberNavController()
    val back = { navController.onTap { popBackStack() } }
    val open = { route: Any -> navController.onTap { navigate(route) } }

    NavHost(navController = navController, startDestination = LibraryRoute) {
        libraryScreen(
            onScan = { open(CategoryPanelRoute) },
            onDocument = { open(OverviewRoute(it)) },
            links =
                LibraryLinks(
                    onImport = { open(ImportRoute) },
                    onExport = { open(ExportRoute(it.toLongArray())) },
                    onCategories = { open(CategoryListRoute) },
                    onTags = { open(TagListRoute) },
                    onSettings = { open(SettingsRoute) },
                ),
        )
        scanScreens(navController, back)
        importScreen(
            onClose = { navController.popBackStack<ImportRoute>(inclusive = true) },
            onNewCategory = { open(CategoryEditRoute()) },
        )
        documentScreen(
            onBack = back,
            onDeleted = { navController.closeDocument() },
            scans =
                DocumentScans(
                    addParts = { navController.scan(ScanTarget.MORE_PARTS, it) },
                    addImage = { navController.scan(ScanTarget.MORE_IMAGES, it) },
                    replacePart = { navController.scan(ScanTarget.REPLACE_PART, it) },
                ),
        )
        managementScreens(navController, back, open)
    }
    RestoreResult()
}

private fun NavGraphBuilder.managementScreens(
    navController: NavController,
    onBack: () -> Unit,
    onOpen: (route: Any) -> Unit,
) {
    categoryListScreen(
        onBack = onBack,
        onCategory = { onOpen(CategoryEditRoute(it)) },
        onNewCategory = { onOpen(CategoryEditRoute()) },
    )
    tagListScreen(onBack)
    categoryEditScreen(onBack = { navController.popBackStack<CategoryEditRoute>(inclusive = true) })
    settingsScreens(
        onBack = onBack,
        onOpen = onOpen,
        onSaved = { navController.popBackStack<CustomFieldRoute>(inclusive = true) },
        links =
            SettingsLinks(
                onCategories = { onOpen(CategoryListRoute) },
                onPrompts = { onOpen(PromptListRoute) },
                onPresets = { onOpen(PresetListRoute) },
                onColumns = { onOpen(ExportColumnsRoute) },
            ),
        licenses = LicenseFiles(R.raw.third_party_license_metadata, R.raw.third_party_licenses),
    )
    exportScreens(navController, onOpen, onBack)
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
        // The confirmation stays behind: the next scan is one step away.
        onCorrect = { document, part -> navController.onTap { navigate(CorrectionRoute(document, part)) } },
        onPart = { document, part -> navController.onTap { navigate(DocumentRoute(document, part)) } },
    )
    overviewScreen(
        OverviewLinks(
            onBack = onBack,
            onNext = { navController.scan(ScanTarget.NEW_DOCUMENT, it) },
            onScanFaces = { navController.scan(ScanTarget.MORE_PARTS, it) },
            onView = { navController.onTap { navigate(DocumentRoute(it)) } },
            onCorrect = { document, part -> navController.onTap { navigate(CorrectionRoute(document, part)) } },
            onPart = { document, part -> navController.onTap { navigate(DocumentRoute(document, part)) } },
        ),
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

/** The detail and the correction show the same document: only one of them is open. */
private fun NavController.closeDocument() {
    if (!popBackStack<CorrectionRoute>(inclusive = true)) popBackStack<DocumentRoute>(inclusive = true)
}

private fun NavController.viewDocument(documentId: Long) =
    navigate(DocumentRoute(documentId)) { popUpTo<LibraryRoute>() }

/** Goes back to the document when the scan was started from one of its screens, and to the library otherwise. */
private fun NavController.finishScan(documentId: Long) {
    if (!popBackStack(DocumentRoute(documentId), inclusive = false) &&
        !popBackStack(OverviewRoute(documentId), inclusive = false)
    ) {
        popBackStack<LibraryRoute>(inclusive = false)
    }
}
