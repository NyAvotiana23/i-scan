package com.iscan.app

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.backup.BackupServiceModule
import com.iscan.core.export.ExportServiceModule
import com.iscan.core.export.testing.FakeExportService
import com.iscan.core.model.BackupService
import com.iscan.core.model.ExportService
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.ScanResult
import com.iscan.core.scanner.FakeDocumentScanner
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

private const val MESSAGE_TIMEOUT_MS = 20_000L
private const val SEARCH_TIMEOUT_MS = 15_000L

/** Takes pictures of the screens, published by the CI. Fails if one cannot be reached or is not accessible. */
@HiltAndroidTest
@UninstallModules(ExportServiceModule::class, BackupServiceModule::class)
class ScreenshotTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val picker = FakePicker()

    @get:Rule(order = 3)
    val compose = createEmptyComposeRule()

    private val exports = FakeExportService()

    @BindValue
    @JvmField
    val exportService: ExportService = exports

    private val backups = FakeBackupService()

    @BindValue
    @JvmField
    val backupService: BackupService = backups

    @Inject
    lateinit var scanner: FakeDocumentScanner

    @Inject
    lateinit var store: ImageStore

    @Inject
    lateinit var recovery: ScanRecovery

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private lateinit var recorder: ScreenRecorder

    @Before
    fun setUp() = hilt.inject()

    @After
    fun restoreTheDevice() {
        automation.shell("cmd uimode night no")
        automation.shell("settings put system font_scale 1.0")
        automation.shell("wm size reset")
    }

    @Test
    fun light() = tour("clair")

    @Test
    fun dark() {
        automation.shell("cmd uimode night yes")
        tour("sombre")
    }

    @Test
    fun largeFonts() {
        automation.shell("settings put system font_scale 2.0")
        tour("police-200")
    }

    @Test
    fun landscape() {
        // The emulator ignores the rotation asked by a test.
        automation.shell("wm size 2400x1080")
        tour("paysage")
    }

    private fun tour(name: String) {
        recorder = ScreenRecorder(compose, name)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitText("Aucun document")
            capture("accueil-vide")
            scanSamples()
            library()
            pendingScans()
            details()
            ExportTour(context, compose, exports, ::capture).run()
            correction()
            search()
            val management = SettingsTour(compose, ::capture)
            management.settings()
            BackupTour(compose, backups, ::capture).run()
            ImportTour(context, compose, picker, ::capture).run()
            management.categories()
            problem()
        }
        recorder.assertAccessible()
    }

    private fun scanSamples() {
        scan("Flyer", context.scanOf(Samples.FLYER, width = 1_200, height = 1_700))
        compose.tap("Terminer")
        val pages = Array(6) { SamplePage("Exposants ${it + 1}", Samples.EXHIBITORS) }
        scan("Livre de salon", context.scanOf(*pages, width = 1_200, height = 1_700))
        capture("confirmation-livre")
        compose.tap("Terminer")
        scan("Carte de visite", context.scanOf(Samples.CARD_FRONT, Samples.CARD_BACK))
        compose.awaitText("Modifier")
        capture("confirmation")
        compose.tap("Terminer")
    }

    private fun scan(
        category: String,
        result: ScanResult,
    ) {
        scanner.result = result
        compose.tap("Scanner")
        compose.awaitText(category)
        capture("choix-categorie")
        compose.tap(category)
        compose.awaitText("Document enregistré", substring = true)
    }

    private fun library() {
        compose.awaitText("carte-001", substring = true)
        capture("accueil")
        compose.awaitText("carte-001", substring = true).reveal().performTouchInput { longClick() }
        capture("selection")
        compose.tapIcon("Supprimer")
        capture("suppression")
        compose.tap("Annuler")
        compose.tapIcon("Quitter la sélection")
    }

    private fun pendingScans() {
        runBlocking { recovery.leaveTwoPending(store, context.scanOf(Samples.CARD_FRONT)) }
        compose.awaitText("Scan en attente 1/2.", substring = true)
        capture("scans-en-attente")
        compose.onAllNodesWithText("Abandonner").onFirst().performClick()
        compose.awaitText("Abandonner ce scan ?")
        capture("abandon")
        compose.tap("Annuler")
        runBlocking { recovery.pending.value.forEach { recovery.discard(it.batchId) } }
    }

    private fun details() {
        compose.awaitText("carte-001", substring = true).reveal().performClick()
        compose.awaitText("Modifier")
        capture("detail-faces")
        compose.tapIcon("Plus d’options")
        capture("detail-menu")
        compose.tap("Réordonner les faces")
        capture("reordonner")
        compose.tap("Terminé")
        compose.awaitText("Modifier")
        Espresso.pressBack()
        compose.awaitText("livre-001", substring = true).reveal().performClick()
        compose.awaitText("Page 1")
        capture("detail-livre")
        Espresso.pressBack()
    }

    private fun correction() {
        compose.awaitText("carte-001", substring = true).reveal().performClick()
        compose.scrollTo(hasText("Relancer l’OCR"))
        capture("detail-texte")
        compose.scrollTo(hasContentDescription("Copier Menuiserie Dupont"))
        compose.tapImage(Offset(0.3f, 0.3f), aspectRatio = 1_700f / 1_100)
        compose.awaitText("Utiliser comme…")
        capture("selection-ligne")
        compose.tap("Utiliser comme…")
        capture("choix-champ")
        compose.await(hasText("Entreprise") and hasClickAction()).reveal().performClick()
        compose.tap("Modifier")
        compose.awaitText("Terminé")
        capture("correction")
        compose.await(hasContentDescription("Options de Menuiserie Dupont")).performClick()
        capture("correction-menu")
        Espresso.pressBack()
        // In landscape, the message covers the end of the list.
        compose.waitUntil(MESSAGE_TIMEOUT_MS) {
            compose.onAllNodes(hasText("Modification enregistrée")).fetchSemanticsNodes().isEmpty()
        }
        compose.scrollTo(hasText("Corriger le texte"))
        compose.tap("Corriger le texte")
        compose.awaitText("Enregistrer")
        capture("correction-clavier")
        compose.tap("Annuler")
        compose.tap("Terminé")
        Espresso.pressBack()
    }

    private fun search() {
        val field = hasSetTextAction()
        compose.await(field).performTextInput("menuiserie")
        compose.waitUntil(SEARCH_TIMEOUT_MS) {
            compose.onAllNodes(hasText("Boulangerie Martin")).fetchSemanticsNodes().isEmpty()
        }
        capture("recherche")
        compose.await(field).performTextInput(" introuvable")
        compose.awaitText("Aucun résultat", substring = true)
        capture("recherche-vide")
        compose.tapIcon("Effacer la recherche")
        Espresso.closeSoftKeyboard()
    }

    private fun problem() {
        scanner.result = ScanResult.Failed
        compose.tap("Scanner")
        compose.tap("Flyer")
        compose.awaitText("Scanner indisponible")
        capture("scanner-indisponible")
    }

    private fun capture(name: String) = recorder.capture(name)
}
