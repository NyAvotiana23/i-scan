package com.iscan.feature.category

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.CategoryError
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CategoryEditViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val brochure = sampleCategory(1, "Brochure", usageCount = 1)
    private val categories = FakeCategoryRepository(brochure)
    private val documents = FakeDocumentRepository(sampleDocument(1, brochure))

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        CategoryEditViewModel(savedState, categories, documents)

    private fun viewModelOf(categoryId: Long) = viewModel(SavedStateHandle(mapOf("categoryId" to categoryId)))

    @Test
    fun createsACategoryFromItsNameOnly() {
        val viewModel = viewModel()
        viewModel.rename("Étiquette")

        viewModel.save()

        val created = categories.all.value.last()
        assertTrue(viewModel.state.value.isDone)
        assertEquals("etiquette", created.settings.prefix)
        assertEquals("etiquettes", created.settings.folder)
        assertEquals(2, created.settings.maxFaces)
    }

    @Test
    fun keepsThePrefixTypedByTheUser() {
        val viewModel = viewModel()
        viewModel.edit { it.copy(prefix = "eti", hasOwnIdentifiers = true) }

        viewModel.rename("Étiquette")

        assertEquals("eti", viewModel.state.value.form.prefix)
    }

    @Test
    fun keepsWhatWasTypedIfAndroidKillsTheApplication() {
        val savedState = SavedStateHandle(mapOf("categoryId" to brochure.id))
        viewModel(savedState).edit { it.copy(maxFaces = 6) }

        assertEquals(
            6,
            viewModel(savedState)
                .state.value.form.maxFaces,
        )
    }

    @Test
    fun hidesACategory() {
        val viewModel = viewModelOf(brochure.id)
        assertTrue(viewModel.state.value.isFrozen)

        viewModel.edit { it.copy(isVisible = false) }
        viewModel.save()

        assertTrue(
            categories.all.value
                .single()
                .isHidden,
        )
    }

    @Test
    fun showsARefusalUntilTheNextChange() {
        categories.refusal = CategoryError.NameTaken
        val viewModel = viewModelOf(brochure.id)

        viewModel.save()
        assertEquals(CategoryError.NameTaken, viewModel.state.value.error)
        assertFalse(viewModel.state.value.isDone)

        viewModel.rename("Autre")
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun namesTheDocumentsThatPreventADeletion() {
        categories.refusal = CategoryError.NotEmpty(1)
        val viewModel = viewModelOf(brochure.id)

        viewModel.delete()

        assertEquals(listOf("brochure-001"), viewModel.state.value.blockingDocuments)
    }
}
