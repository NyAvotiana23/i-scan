package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportContent
import com.iscan.core.model.Outcome
import com.iscan.core.model.PresetError
import com.iscan.core.model.PresetOptions
import com.iscan.core.model.PromptDefaults
import com.iscan.core.model.PromptError
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
internal class PromptRepositoryTest {
    @get:Rule
    val rule = DatabaseRule()

    private val prompts get() = rule.prompts
    private val presets get() = rule.presets
    private val original by lazy {
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext.resources
            .defaultResearchPrompt()
    }

    @Test
    fun shipsThePromptWithTheRuleAboutCorrections() {
        assertTrue(original.startsWith("Tu es chargé de recherche"))
        val rule =
            "- Les valeurs corrigées manuellement sont plus fiables que le texte OCR. " +
                "Une entreprise marquée \"à vérifier\" doit être confirmée."
        assertTrue(rule in original)
    }

    @Test
    fun changesThenRestoresTheProvidedPrompt() =
        runBlocking {
            val provided = prompts.prompts.first().single()
            assertEquals(original, provided.text)

            prompts.update(provided.id, "Mon texte", "Autre").value()
            rule.restart()
            val changed = prompts.prompts.first().single()
            assertEquals(listOf("Mon texte", "Autre"), listOf(changed.name, changed.text))
            assertEquals(original, changed.originalText)
            assertEquals(Outcome.Failure(PromptError.BUILT_IN), prompts.delete(provided.id))

            prompts.update(provided.id, "Mon texte", original).value()
            // Follows the next versions of the application again.
            assertEquals(
                null,
                rule.database
                    .prompts()
                    .find(provided.id)
                    ?.text,
            )
        }

    @Test
    fun checksNamesAndTexts() =
        runBlocking {
            val id = prompts.create(" Été ", "Texte").value()
            assertEquals(
                "Été",
                prompts.prompts
                    .first()
                    .last()
                    .name,
            )
            assertEquals(Outcome.Failure(PromptError.NAME_TAKEN), prompts.create("ete", "Texte"))
            assertEquals(Outcome.Failure(PromptError.NAME_BLANK), prompts.create(" ", "Texte"))
            assertEquals(Outcome.Failure(PromptError.TEXT_BLANK), prompts.update(id, "Été", " "))
            assertEquals(Outcome.Failure(PromptError.NOT_FOUND), prompts.update(99, "Autre", "Texte"))
            prompts.update(id, "ÉTÉ", "Texte").value()
        }

    @Test
    fun aDeletedPromptIsReplacedWhereItWasChosen() =
        runBlocking {
            val provided =
                prompts.prompts
                    .first()
                    .single()
                    .id
            val category = rule.category("flyer").id
            val mine = prompts.create("Le mien", "Texte").value()
            prompts.setGeneral(mine).value()
            prompts.setForCategory(category, mine).value()
            presets.create("Flyers", options(setOf(category), mine)).value()
            assertEquals(PromptDefaults(mine, mapOf(category to mine)), prompts.defaults.first())

            prompts.delete(mine).value()

            assertEquals(PromptDefaults(provided), prompts.defaults.first())
            assertEquals(
                options(setOf(category), null),
                presets.presets
                    .first()
                    .single()
                    .options,
            )
        }

    @Test
    fun aPresetNeverBecomesAnExportOfEverything() =
        runBlocking {
            val category = rule.createCategory("Affiche")
            presets.create("Affiches", options(setOf(category), null)).value()
            presets.create("Tout", options(null, null)).value()

            rule.categories.delete(category).value()

            assertEquals(listOf(emptySet<Long>(), null), presets.presets.first().map { it.options.categoryIds })
        }

    @Test
    fun renamesAndDeletesAPreset() =
        runBlocking {
            val id = presets.create("Zèbre", options(null, null)).value()
            presets.create("Autre", options(null, null)).value()
            assertEquals(Outcome.Failure(PresetError.NAME_TAKEN), presets.rename(id, "AUTRE"))
            assertEquals(Outcome.Failure(PresetError.NAME_BLANK), presets.rename(id, " "))
            assertEquals(Outcome.Failure(PresetError.NOT_FOUND), presets.rename(99, "X"))
            presets.rename(id, "Abeille").value()
            assertEquals(listOf("Abeille", "Autre"), presets.presets.first().map { it.name })

            presets.delete(id).value()

            assertEquals(listOf("Autre"), presets.presets.first().map { it.name })
        }

    private fun options(
        categoryIds: Set<Long>?,
        promptId: Long?,
    ) = PresetOptions(
        categoryIds = categoryIds,
        content = ExportContent.FULL_ZIP,
        columns = listOf(ExportColumn.Provided.DOCUMENT_ID, ExportColumn.Custom(4)),
        documentsPerLot = 25,
        promptId = promptId,
    )
}
