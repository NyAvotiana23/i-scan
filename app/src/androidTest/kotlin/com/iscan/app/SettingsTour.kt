package com.iscan.app

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso

/** Pictures of the settings and of the categories, opened from the menu of the library. */
class SettingsTour(
    private val compose: ComposeTestRule,
    private val capture: (String) -> Unit,
) {
    fun settings() {
        compose.tapIcon("Plus d’options")
        compose.tap("Réglages")
        compose.awaitText("Champs")
        capture("reglages")
        compose.awaitText("Espace utilisé").performScrollTo()
        capture("reglages-fin")
        compose.tap("Licences")
        compose.await(hasScrollToNodeAction())
        capture("licences")
        Espresso.pressBack()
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
        leaveForm()
        compose.awaitText("Champs fournis")
        Espresso.pressBack()
        compose.awaitText("Pays des téléphones")
        Espresso.pressBack()
    }

    fun categories() {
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
        compose.onRoot().performTouchInput { swipeDown() }
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Brochure")
        Espresso.closeSoftKeyboard()
        leaveForm()
        compose.awaitText("Livre de salon")
        Espresso.pressBack()
    }

    /** What was typed is not saved: leaving asks first. */
    private fun leaveForm() {
        Espresso.pressBack()
        compose.awaitText("Quitter sans enregistrer ?")
        capture("quitter")
        compose.tap("Quitter")
    }
}
