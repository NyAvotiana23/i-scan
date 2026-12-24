package com.iscan.app

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import java.io.File

/** Pictures of the import screens, from the menu of the library to the report. */
class ImportTour(
    private val context: Context,
    private val compose: ComposeTestRule,
    private val picker: FakePicker,
    private val capture: (String) -> Unit,
) {
    fun run() {
        picker.files = files()
        compose.tapIcon("Plus d’options")
        capture("accueil-menu")
        compose.tap("Importer")
        compose.awaitText("Choisir des photos")
        capture("import-fichiers")
        compose.tap("Choisir des fichiers ou des PDF")
        compose.awaitText("Dans quelle catégorie ?")
        capture("import-categorie")
        compose.tap("Carte de visite")
        compose.awaitText("Combien de pages par document ?")
        capture("import-decoupage")
        compose.tap("2")
        preview()
        compose.awaitText("Importer 5 documents").performClick()
        compose.awaitText("Import terminé")
        capture("import-bilan")
        compose.tap("Terminer")
        compose.awaitText("Documents")
    }

    private fun preview() {
        compose.await(hasContentDescription("Options du document 1"))
        compose.tap("Changer le regroupement")
        compose.tap("Plusieurs images = un document")
        capture("import-regroupement")
        compose.tap("Appliquer")
        compose.await(hasContentDescription("Options du document 1"))
        capture("import-apercu")
        compose.tapIcon("Options du document 1")
        capture("import-menu")
        compose.tap("Modifier les images")
        compose.await(hasContentDescription("Options de cuisines.pdf, page 1"))
        capture("import-images")
        compose.tap("Terminé")
        compose.tap("Voir les doublons, retraits et erreurs")
        compose.awaitText("Impossibles à importer")
        capture("import-non-repris")
        Espresso.pressBack()
    }

    private fun files(): List<File> {
        val images =
            context.filesOf(
                SamplePage("Toitures Bernard", listOf("02 34 56 78 90")),
                SamplePage("Depuis 1987", paper = Color.rgb(90, 30, 30), ink = Color.WHITE),
                SamplePage("Jardins Clairs", listOf("jardins@exemple.fr"), Color.rgb(220, 240, 215)),
            )
        val copy = File(context.cacheDir, "scan 1 - copie.jpg").also { images.first().copyTo(it, overwrite = true) }
        val broken = File(context.cacheDir, "tarifs.pdf").apply { writeText("%PDF-1.4 broken") }
        return images + copy + broken + pdf()
    }

    private fun pdf(): File {
        val document = PdfDocument()
        repeat(PDF_PAGES) { index ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(340, 220, index + 1).create())
            page.canvas.drawText("Cuisines Leroy ${index + 1}", 30f, 60f, Paint().apply { textSize = 28f })
            document.finishPage(page)
        }
        return File(context.cacheDir, "cuisines.pdf").also { file ->
            file.outputStream().use(document::writeTo)
            document.close()
        }
    }

    private companion object {
        const val PDF_PAGES = 5
    }
}
