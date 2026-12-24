package com.iscan.feature.category

import com.iscan.core.model.CategoryError
import com.iscan.core.model.StorageError
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class CategoryListViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val categories = FakeCategoryRepository(sampleCategory(1, "Brochure"), sampleCategory(2, "Affiche"))
    private val viewModel by lazy { CategoryListViewModel(categories) }

    @Test
    fun savesTheNewOrder() {
        viewModel.reorder(listOf(2, 1))

        assertEquals(listOf(2L, 1L), categories.all.value.map { it.id })
        assertNull(viewModel.refusal.value)
    }

    @Test
    fun tellsWhenTheOrderIsNotSaved() {
        categories.refusal = CategoryError.Storage(StorageError.NOT_ENOUGH_SPACE)

        viewModel.reorder(listOf(2, 1))

        assertEquals(categories.refusal, viewModel.refusal.value)
    }
}
