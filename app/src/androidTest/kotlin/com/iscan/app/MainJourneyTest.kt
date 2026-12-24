package com.iscan.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.scanner.FakeDocumentScanner
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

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
            assertEquals(listOf(2, 2), scanner.pageLimits)

            compose.tap("Terminer")
            compose.awaitText("carte-001", substring = true).assertIsDisplayed()
            compose.awaitText("carte-002", substring = true).assertIsDisplayed().performClick()

            compose.awaitText("Ajouter une face").assertIsDisplayed()
            compose.awaitText("Face 1").assertIsDisplayed()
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
            compose.tap("Catalogue")
            compose.awaitText("catalogue-001 · 2 pages", substring = true).assertIsDisplayed()
            compose.tap("Continuer le livre")
            compose.awaitText("catalogue-001 · 4 pages", substring = true).assertIsDisplayed()
        }
    }
}
