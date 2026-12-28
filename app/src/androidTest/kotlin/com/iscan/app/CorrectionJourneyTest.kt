package com.iscan.app

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.scanner.FakeDocumentScanner
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

private const val MAX_TAPS = 3
private const val OCR_TIMEOUT_MS = 30_000L
private const val KEYBOARD_TIMEOUT_MS = 15_000L
private const val WIDTH = 1_700
private const val HEIGHT = 1_100

/** Reads, corrects, reads again and searches, with the real text recognition and database. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class CorrectionJourneyTest {
    @get:Rule(order = 0)
    val emptyDatabase = EmptyDatabaseRule()

    @get:Rule(order = 1)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var scanner: FakeDocumentScanner

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var taps = 0

    // The slogan comes first: it is wrongly proposed as the company.
    private val card = SamplePage("Portes et escaliers", listOf("Menuiserie Dupont", "01 23 45 67 89"))

    /** Middle of « Menuiserie Dupont », where [scanOf] draws it. */
    private val companyLine = Offset(0.25f, 0.465f)

    @Before
    fun setUp() = hilt.inject()

    @Test
    fun correctsTheCompanyInThreeTapsAndNeverLosesIt() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            scanner.result = context.scanOf(card, width = WIDTH, height = HEIGHT)
            compose.tap("Scanner")
            compose.tap("Carte de visite")
            compose.awaitText("Portes et escaliers")
            // Correcting from the confirmation comes back to it, ready for the next scan.
            compose.tap("Modifier")
            theArrowOnlyEndsTheTyping(screen)
            compose.tap("Terminé")
            compose.awaitText("Scanner le suivant").assertIsDisplayed()
            compose.tap("Voir")
            compose.await(hasContentDescription("Copier Portes et escaliers"))

            counted { compose.tapImage(companyLine, WIDTH.toFloat() / HEIGHT) }
            counted { compose.tap("Utiliser comme…") }
            counted { compose.await(hasText("Entreprise") and hasClickAction()).performClick() }
            assertCompanyIsCorrected()
            assertTrue("$taps taps", taps <= MAX_TAPS)

            readAgain()
            assertCompanyIsCorrected()

            Espresso.pressBack()
            search()
        }
    }

    @Test
    fun correctsATouchedLine() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            scanner.result = context.scanOf(card, width = WIDTH, height = HEIGHT)
            compose.tap("Scanner")
            compose.tap("Carte de visite")
            compose.awaitText("Portes et escaliers")
            compose.tap("Voir")
            compose.await(hasContentDescription("Copier Portes et escaliers"))

            compose.tapImage(companyLine, WIDTH.toFloat() / HEIGHT)
            compose.await(hasText("Utiliser comme…"))
            compose.tap("Modifier")
            compose.await(hasSetTextAction() and hasText("Menuiserie Dupont")).performTextInput(" fils")
            screen.awaitKeyboard(isShown = true)
            compose.tap("Enregistrer")

            compose.scrollTo(hasText("Menuiserie Dupont fils"))
            compose.await(hasText("Menuiserie Dupont fils")).assertIsDisplayed()
        }
    }

    private fun theArrowOnlyEndsTheTyping(screen: ActivityScenario<MainActivity>) {
        compose.await(hasText("Portes et escaliers") and hasClickAction()).performClick()
        compose.await(hasSetTextAction())
        screen.awaitKeyboard(isShown = true)
        compose.await(hasSetTextAction()).performTextInput(" !")
        compose.await(hasContentDescription("Retour")).performClick()
        compose.awaitText("Saisie non enregistrée").assertIsDisplayed()
        compose.tap("Reprendre")
        compose.tap("Annuler")
        screen.awaitKeyboard(isShown = false)
    }

    /**
     * The first keyboard can take seconds to appear. If it comes after the typing, it moves the image
     * under the tap on a line.
     */
    private fun ActivityScenario<MainActivity>.awaitKeyboard(isShown: Boolean) =
        compose.waitUntil(KEYBOARD_TIMEOUT_MS) {
            var height = 0
            onActivity { activity ->
                val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
                height = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            }
            (height > 0) == isShown
        }

    private fun counted(tap: () -> Unit) {
        tap()
        taps++
    }

    private fun assertCompanyIsCorrected() {
        compose.await(hasContentDescription("Copier Menuiserie Dupont")).assertIsDisplayed()
        compose.await(hasContentDescription("Corrigé à la main")).assertIsDisplayed()
    }

    private fun readAgain() {
        val rerun = hasText("Relancer l’OCR")
        // The message covers the end of the list for a while.
        compose.waitUntil(OCR_TIMEOUT_MS) {
            compose.onAllNodes(hasText("Modification enregistrée")).fetchSemanticsNodes().isEmpty()
        }
        compose.scrollTo(rerun)
        compose.await(rerun).performClick()
        compose.awaitText("Nouvelle lecture lancée", substring = true)
        // The button only comes back once the image has been read.
        compose.waitUntil(OCR_TIMEOUT_MS) { compose.onAllNodes(rerun).fetchSemanticsNodes().isNotEmpty() }
        compose.scrollTo(hasContentDescription("Copier Menuiserie Dupont"))
    }

    private fun search() {
        val field = hasSetTextAction()
        compose.await(field).performTextInput("dupont")
        compose.awaitText("Menuiserie Dupont", substring = true).assertIsDisplayed()
        compose.await(field).performTextInput(" introuvable")
        compose.awaitText("Aucun résultat", substring = true).assertIsDisplayed()
    }
}
