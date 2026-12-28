package com.iscan.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.ScanResult
import com.iscan.core.scanner.FakeDocumentScanner
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

// Taller than the screen.
private const val LONG_LIST = 12

/** Main journey with a fake scanner, and the real database and files. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MainJourneyTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var scanner: FakeDocumentScanner

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var documents: DocumentRepository

    @Inject
    lateinit var store: ImageStore

    @Inject
    lateinit var recovery: ScanRecovery

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val front = SamplePage("Menuiserie Dupont")
    private val back = SamplePage("Portes et fenêtres")

    @Before
    fun setUp() = hilt.inject()

    @Test
    fun scansTwoCardsInARowThenOpensOne() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitText("Aucun document").assertIsDisplayed()
            scanner.result = context.scanOf(front, back)
            compose.tap("Scanner")
            compose.tap("Carte de visite")
            compose.awaitText("carte-001 · 2 faces", substring = true).assertIsDisplayed()

            // A single tap goes from one card to the next.
            scanner.result = context.scanOf(front)
            compose.tap("Scanner le suivant")
            compose.awaitText("carte-002 · 1 face", substring = true).assertIsDisplayed()
            assertEquals(listOf(50, 50), scanner.pageLimits)

            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true).assertIsDisplayed()
            compose.awaitText("carte-002", substring = true).assertIsDisplayed().performClick()

            compose.awaitText("Modifier").assertIsDisplayed()
            compose.awaitText("Face 1").assertIsDisplayed()
        }
    }

    @Test
    fun addsFacesAndTagsThenFiltersTheList() {
        ActivityScenario.launch(MainActivity::class.java).use {
            scanner.result = context.scanOf(front, back)
            compose.tap("Scanner")
            compose.tap("Flyer")
            compose.awaitText("flyer-001 · 2 faces", substring = true)
            compose.tap("Ajouter un libellé")
            compose.await(hasSetTextAction()).performTextInput("Salon du bois")
            compose.tap("Créer « Salon du bois »")
            compose.tap("Terminé")
            compose.awaitText("Salon du bois").assertIsDisplayed()

            compose.tap("Voir")
            compose.await(hasContentDescription("Ajouter une face")).performClick()
            compose.tap("Prendre une photo")
            compose.awaitText("Face 4").assertIsDisplayed()

            Espresso.pressBack()
            compose.tap("Libellés")
            compose.await(hasText("Salon du bois") and hasAnyAncestor(isDialog())).performClick()
            compose.tap("Terminé")
            compose.awaitText("flyer-001", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun aDoubleTapOpensOneScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitText("Scanner").performTouchInput { doubleClick() }
            compose.awaitText("Que scannez-vous ?")

            Espresso.pressBack()

            compose.awaitText("Aucun document").assertIsDisplayed()
        }
    }

    @Test
    fun showsTheNewDocumentAtTheTopOfALongList() {
        runBlocking {
            val images = (context.scanOf(front) as ScanResult.Scanned).images
            val category = categories.observeForScan().first().first { it.settings.prefix == "carte" }
            repeat(LONG_LIST) { documents.create(category.id, images) }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitText("carte-012", substring = true).assertIsDisplayed()
            scanner.result = context.scanOf(back)
            compose.tap("Scanner")
            compose.tap("Carte de visite")

            compose.tap("Terminer")

            compose.awaitText("carte-013", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun givesUpOnePendingScanAtATime() {
        runBlocking { recovery.leaveTwoPending(store, context.scanOf(front)) }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.awaitText("Scan en attente 1/2.", substring = true).assertIsDisplayed()
            compose.onAllNodesWithText("Abandonner").onFirst().performClick()
            compose.awaitText("Abandonner ce scan ?")
            compose.await(hasText("Abandonner") and hasAnyAncestor(isDialog())).performClick()

            compose.awaitText("Un scan est en attente", substring = true).assertIsDisplayed()
            compose.awaitText("Sa catégorie a été supprimée.", substring = true).assertIsDisplayed()
            assertEquals(listOf(DocumentError.CategoryNotFound), recovery.pending.value.map { it.cause })
        }
    }

    @Test
    fun scansWithANewCategoryAndContinuesABook() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.tap("Scanner")
            compose.tap("Nouvelle catégorie")
            compose.typeCategory("Catalogue")
            compose.tap("Pages")
            compose.tap("Créer la catégorie")

            scanner.result = context.scanOf(front, back)
            // Not the name still typed in the form, which may be closing.
            compose.await(hasText("Catalogue") and !hasSetTextAction()).performClick()
            compose.awaitText("catalogue-001 · 2 pages", substring = true).assertIsDisplayed()
            compose.tap("Continuer le livre")
            compose.awaitText("catalogue-001 · 4 pages", substring = true).assertIsDisplayed()
        }
    }
}
