package com.iscan.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.export.ExportServiceModule
import com.iscan.core.export.testing.FakeExportService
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
import java.io.File
import javax.inject.Inject

private const val IMAGE_LOADING_MS = 1_500L
private const val SEARCH_TIMEOUT_MS = 15_000L

/** Takes pictures of the main screens, published by the CI. Fails only if a screen cannot be reached. */
@HiltAndroidTest
@UninstallModules(ExportServiceModule::class)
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

    @Inject
    lateinit var scanner: FakeDocumentScanner

    @Inject
    lateinit var store: ImageStore

    @Inject
    lateinit var recovery: ScanRecovery

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    private var look = ""

    @Before
    fun setUp() = hilt.inject()

    @After
    fun restoreTheDevice() {
        shell("cmd uimode night no")
        shell("settings put system font_scale 1.0")
    }

    @Test
    fun light() = tour("clair")

    @Test
    fun dark() {
        shell("cmd uimode night yes")
        tour("sombre")
    }

    @Test
    fun largeFonts() {
        shell("settings put system font_scale 2.0")
        tour("police-200")
    }

    private fun tour(name: String) {
        look = name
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
            settings()
            ImportTour(context, compose, picker, ::capture).run()
            categories()
            problem()
        }
    }

    private fun scanSamples() {
        scan("Flyer", context.scanOf(FLYER, width = 1_200, height = 1_700))
        compose.tap("Terminer")
        val pages = Array(6) { SamplePage("Exposants ${it + 1}", EXHIBITORS) }
        scan("Livre de salon", context.scanOf(*pages, width = 1_200, height = 1_700))
        capture("confirmation-livre")
        compose.tap("Terminer")
        scan("Carte de visite", context.scanOf(CARD_FRONT, CARD_BACK))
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
        compose.awaitText("carte-001", substring = true).performTouchInput { longClick() }
        capture("selection")
        compose.tapIcon("Supprimer")
        capture("suppression")
        compose.tap("Annuler")
        compose.tapIcon("Quitter la sélection")
    }

    private fun pendingScans() {
        runBlocking { recovery.leaveTwoPending(store, context.scanOf(CARD_FRONT)) }
        compose.awaitText("Scan en attente 1/2.", substring = true)
        capture("scans-en-attente")
        compose.onAllNodesWithText("Abandonner").onFirst().performClick()
        compose.awaitText("Abandonner ce scan ?")
        capture("abandon")
        compose.tap("Annuler")
        runBlocking { recovery.pending.value.forEach { recovery.discard(it.batchId) } }
    }

    private fun details() {
        compose.awaitText("carte-001", substring = true).performClick()
        compose.awaitText("Modifier")
        capture("detail-faces")
        compose.tapIcon("Plus d’options")
        capture("detail-menu")
        compose.tap("Réordonner les faces")
        capture("reordonner")
        compose.tap("Terminé")
        compose.awaitText("Modifier")
        Espresso.pressBack()
        compose.awaitText("livre-001", substring = true).performClick()
        compose.awaitText("Page 1")
        capture("detail-livre")
        Espresso.pressBack()
    }

    private fun correction() {
        compose.awaitText("carte-001", substring = true).performClick()
        compose.scrollTo(hasText("Relancer l’OCR"))
        capture("detail-texte")
        compose.scrollTo(hasContentDescription("Copier Menuiserie Dupont"))
        compose.tapImage(Offset(0.3f, 0.3f), aspectRatio = 1_700f / 1_100)
        compose.awaitText("Utiliser comme…")
        capture("selection-ligne")
        compose.tap("Utiliser comme…")
        capture("choix-champ")
        compose.await(hasText("Entreprise") and hasClickAction()).performClick()
        compose.tap("Modifier")
        compose.awaitText("Terminé")
        capture("correction")
        compose.await(hasContentDescription("Options de Menuiserie Dupont")).performClick()
        capture("correction-menu")
        Espresso.pressBack()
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

    private fun settings() {
        compose.tapIcon("Plus d’options")
        compose.tap("Réglages")
        compose.awaitText("Champs")
        capture("reglages")
        compose.tap("Champs")
        compose.awaitText("Nouveau champ")
        capture("champs")
        compose.tap("Nouveau champ")
        compose.awaitText("Essai")
        Espresso.closeSoftKeyboard()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("Devis")
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("Devis")
        Espresso.closeSoftKeyboard()
        capture("champ-creation")
        repeat(3) { Espresso.pressBack() }
    }

    private fun categories() {
        compose.tapIcon("Plus d’options")
        compose.tap("Catégories")
        compose.awaitText("Flyer")
        capture("categories")
        compose.tap("Flyer")
        compose.awaitText("Options avancées")
        capture("categorie-modification")
        Espresso.pressBack()
        compose.tap("Nouvelle catégorie")
        compose.awaitText("Options avancées")
        capture("categorie-creation")
        compose.tap("Options avancées")
        compose.onRoot().performTouchInput { swipeUp() }
        capture("categorie-options")
        Espresso.pressBack()
        Espresso.pressBack()
    }

    private fun problem() {
        scanner.result = ScanResult.Failed
        compose.tap("Scanner")
        compose.tap("Flyer")
        compose.awaitText("Scanner indisponible")
        capture("scanner-indisponible")
    }

    /** Pictures of the whole screen, system bars and dialogs included. */
    private fun capture(name: String) {
        compose.waitForIdle()
        // Images are decoded outside of Compose, which does not wait for them.
        Thread.sleep(IMAGE_LOADING_MS)
        val folder = checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
        File(folder, "$look-$name.png").outputStream().use {
            automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun shell(command: String) {
        // Reading until the end waits for the command.
        automation.executeShellCommand(command).use { output ->
            ParcelFileDescriptor.AutoCloseInputStream(output).readBytes()
        }
    }

    private companion object {
        val CARD_FRONT =
            SamplePage(
                "Menuiserie Dupont",
                listOf("Portes, fenêtres, escaliers", "01 23 45 67 89", "contact@exemple.fr"),
            )
        val CARD_BACK =
            SamplePage("Devis gratuit", listOf("12 rue des Lilas", "69000 Lyon"), Color.rgb(23, 56, 74), Color.WHITE)
        val FLYER =
            SamplePage("Boulangerie Martin", listOf("Pain au levain", "Ouvert le dimanche"), Color.rgb(255, 222, 168))
        val EXHIBITORS =
            listOf("A12  Atelier du Bois", "A14  Cuisines Leroy", "B02  Toitures Bernard", "B07  Jardins Clairs")
    }
}
