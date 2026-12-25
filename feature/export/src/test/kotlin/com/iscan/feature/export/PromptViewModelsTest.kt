package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.PromptError
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PromptViewModelsTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val prompts = promptRepository()
    private val flyer = sampleCategory(10, "Flyer")

    @Test
    fun restoresTheOriginalTextOfTheProvidedPrompt() {
        val viewModel = edit("promptId" to 1L)
        assertFalse(viewModel.state.value.canRestore)

        viewModel.write("Autre")
        viewModel.save()
        assertEquals("Autre", stored(1).text)

        val again = edit("promptId" to 1L)
        assertTrue(again.state.value.canRestore)
        again.restoreOriginal()
        again.save()
        assertEquals("Original", stored(1).text)
        assertTrue(again.state.value.isDone)
    }

    @Test
    fun duplicatesAPromptWithoutChangingIt() {
        val viewModel = edit("copyOf" to 1L, "name" to "Recherche (copie)")
        viewModel.write("Original et plus")
        viewModel.save()

        assertEquals("Original", stored(1).text)
        assertEquals(
            "Original et plus",
            prompts.prompts.value
                .single { it.name == "Recherche (copie)" }
                .text,
        )
    }

    @Test
    fun explainsRefusals() {
        val viewModel = edit()
        viewModel.save()
        assertEquals(PromptError.NAME_BLANK, viewModel.state.value.error)

        viewModel.rename("recherche")
        viewModel.save()
        assertEquals(PromptError.TEXT_BLANK, viewModel.state.value.error)

        viewModel.write("Texte")
        viewModel.save()
        assertEquals(PromptError.NAME_TAKEN, viewModel.state.value.error)
    }

    @Test
    fun deletesAPromptWhereverItWasChosen() =
        runTest {
            val id = prompts.create("Flyers", "Texte").value()
            val viewModel = PromptListViewModel(prompts, FakeCategoryRepository(flyer))
            viewModel.setGeneral(stored(id))
            viewModel.setForCategory(flyer, id)
            assertEquals(id, prompts.defaults.value.promptFor(setOf(flyer.id)))

            viewModel.delete(stored(id))
            assertEquals(1L, prompts.defaults.value.promptFor(setOf(flyer.id)))

            viewModel.delete(stored(1))
            assertEquals(PromptError.BUILT_IN, viewModel.error.value)
        }

    private fun edit(vararg arguments: Pair<String, Any>) =
        PromptEditViewModel(SavedStateHandle(arguments.toMap()), prompts)

    private fun stored(id: Long) = prompts.prompts.value.first { it.id == id }
}
