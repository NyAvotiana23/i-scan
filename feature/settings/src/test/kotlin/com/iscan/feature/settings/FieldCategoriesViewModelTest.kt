package com.iscan.feature.settings

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.ReapplyProgress
import com.iscan.core.ui.testing.FakeCategoryRepository
import com.iscan.core.ui.testing.FakeFieldRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FieldCategoriesViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val fields = FakeFieldRepository()

    @Test
    fun turnsAFieldOffInOneCategoryThenRestoresIt() =
        runTest {
            val categories = FakeCategoryRepository(sampleCategory(1, "Carte"), sampleCategory(2, "Flyer"))
            val viewModel =
                FieldCategoriesViewModel(SavedStateHandle(mapOf("type" to "PHONE")), categories, fields)

            viewModel.setEnabled(categoryId = 2, isEnabled = false)
            val switches = viewModel.switches.first { list -> list.any { !it.isEnabled } }
            assertEquals(listOf("Flyer"), switches.filterNot { it.isEnabled }.map { it.name })

            viewModel.restore()
            viewModel.switches.first { list -> list.isNotEmpty() && list.all { it.isEnabled } }
        }

    @Test
    fun saysWhenTheDocumentsAreUpToDate() =
        runTest {
            val viewModel = ReapplyViewModel(fields)
            val seen = mutableListOf<ReapplyState>()
            seen += viewModel.state.first()
            fields.progress.value = ReapplyProgress(1, 4)
            seen += viewModel.state.first { it is ReapplyState.Running }
            fields.progress.value = null
            seen += viewModel.state.first { it == ReapplyState.Done }

            assertEquals(
                listOf(ReapplyState.Idle, ReapplyState.Running(ReapplyProgress(1, 4)), ReapplyState.Done),
                seen,
            )
        }
}
