package com.iscan.app

import android.content.Context
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.iscan.core.export.testing.FakeExportService
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportState
import java.io.File
import java.time.OffsetDateTime

/** Pictures of the export screens. The service is replaced: this test chooses each state. */
class ExportTour(
    private val context: Context,
    private val compose: ComposeTestRule,
    private val service: FakeExportService,
    private val capture: (String) -> Unit,
) {
    fun run() {
        service.overview.value = ExportOverview(12, 8_400_000, 3, setOf(1, 2))
        compose.tapIcon("Plus d’options")
        compose.tap("Exporter")
        compose.awaitText("12 documents", substring = true)
        capture("export-choix")
        options()
        columns()
        prompts()
        presets()
        progress()
        Espresso.pressBack()
        compose.awaitText("Documents")
    }

    private fun options() {
        reach("Par catégorie")
        reach("Livre de salon")
        reach("Découper en lots")
        capture("export-options")
        reach("Par période")
        reach("Du")
        compose.awaitText("Choisir")
        capture("export-date")
        compose.tap("Annuler")
        reach("Par catégorie")
    }

    private fun columns() {
        reach("Colonnes du CSV")
        compose.awaitText("Identifiant du document")
        compose.tap("Numéro")
        capture("export-colonnes")
        // The settings outlive a test: a column left out would be at the end of the list next time, out of sight.
        compose.tap("Rétablir")
        Espresso.pressBack()
    }

    private fun prompts() {
        reach("Prompt")
        compose.awaitText("Automatique")
        capture("export-prompt")
        compose.tap("Annuler")
        compose.tapIcon("Plus d’options")
        compose.tap("Gérer les prompts")
        compose.await(hasContentDescription("Options de Recherche d’entreprises"))
        capture("prompts")
        compose.tapIcon("Options de Recherche d’entreprises")
        compose.tap("Dupliquer")
        compose.awaitText("Recherche d’entreprises (copie)")
        capture("prompt-modification")
        compose.tap("Enregistrer")
        compose.await(hasContentDescription("Options de Recherche d’entreprises (copie)"))
        Espresso.pressBack()
    }

    private fun presets() {
        reach("Enregistrer comme modèle")
        compose.await(hasSetTextAction()).performTextInput("Livres du mois")
        capture("export-nom-modele")
        compose.tap("Enregistrer")
        compose.awaitText("Livres du mois")
        reach("Livres du mois")
        compose.awaitText("Textes pas encore lus")
        capture("export-textes-non-lus")
        compose.tap("Attendre")
    }

    private fun progress() {
        compose.awaitText("En attente des textes")
        capture("export-attente")
        service.state.value = ExportState.Running(34, 80)
        compose.awaitText("34 sur 80 images")
        capture("export-progression")
        service.state.value = ExportState.Failed(ExportError.NOT_ENOUGH_SPACE)
        compose.awaitText("L’export a échoué")
        capture("export-echec")
        service.state.value = ExportState.Done(result())
        compose.tap("Copier le prompt")
        compose.awaitText("Prompt copié", substring = true)
        capture("export-termine")
        compose.tap("Terminer")
        compose.awaitText("Quitter sans enregistrer ?")
        capture("export-quitter")
        compose.tap("Quitter")
        compose.awaitText("Documents")
        compose.tapIcon("Plus d’options")
        compose.tap("Exporter")
        compose.awaitText("12 documents", substring = true)
        compose.tapIcon("Plus d’options")
        compose.tap("Gérer les modèles")
        compose.await(hasContentDescription("Options de Livres du mois"))
        capture("modeles")
        Espresso.pressBack()
        compose.awaitText("12 documents", substring = true)
    }

    /** Scrolls to a choice of the form, then taps it. */
    private fun reach(text: String) {
        compose.await(hasText(text) and !hasSetTextAction()).performScrollTo().performClick()
    }

    private fun result(): ExportResult {
        val folder = File(context.cacheDir, "exports").apply { mkdirs() }
        val files =
            (1..2).map { lot ->
                File(folder, "export_20261205_143210_livres_lot-00$lot.zip").apply { writeText("zip") }
            }
        return ExportResult(files, ExportContent.FULL_ZIP, 12, 8_100_000, "Le prompt", OffsetDateTime.now())
    }
}
