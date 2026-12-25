package com.iscan.feature.settings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.StorageError
import com.iscan.core.ui.testing.FakeDocumentRepository
import com.iscan.core.ui.testing.FakeFieldRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleDocument
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CustomFieldViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val stand = CustomField(1, "Stand", "stand", CustomFieldDefinition.Keywords(listOf("Stand", "Box")))
    private val fields = FakeFieldRepository(stand)
    private val document = sampleDocument(1, sampleCategory(1, "Carte"))

    private fun viewModel(
        fieldId: Long? = null,
        documents: FakeDocumentRepository = FakeDocumentRepository(document),
    ) = CustomFieldViewModel(SavedStateHandle(mapOf(FIELD_ID to fieldId)), fields, documents)

    @Test
    fun triesTheRuleWhileItIsTyped() =
        runTest {
            val viewModel = viewModel()
            viewModel.edit(CustomFieldForm(name = "Hall", keywords = " Hall , ,Halle"))

            val preview = viewModel.preview.first { it?.values.orEmpty().isNotEmpty() }

            assertEquals(listOf("Hall", "Halle"), preview?.values)
            assertEquals(document.id, preview?.document?.id)
            // The preview runs on another thread: it must end before the main dispatcher goes away.
            viewModel.viewModelScope.coroutineContext.job
                .cancelAndJoin()
        }

    @Test
    fun offersToApplyANewFieldToTheDocuments() =
        runTest {
            val viewModel = viewModel()
            viewModel.edit(CustomFieldForm(name = "Hall", isAdvanced = true, pattern = "Hall ([0-9]+)"))
            viewModel.save()
            viewModel.state.first { it.step == CustomFieldState.Step.SAVED }

            viewModel.finish(applyToDocuments = true)

            viewModel.state.first { it.step == CustomFieldState.Step.CLOSED }
            assertEquals(1, fields.reapplyCount)
            assertEquals(
                CustomFieldDefinition.Expression("Hall ([0-9]+)"),
                fields.all.value
                    .last()
                    .definition,
            )
        }

    @Test
    fun closesAtOnceWithoutAnyDocument() =
        runTest {
            val viewModel = viewModel(documents = FakeDocumentRepository())
            viewModel.edit(CustomFieldForm(name = "Hall", keywords = "Hall"))

            viewModel.save()

            viewModel.state.first { it.step == CustomFieldState.Step.CLOSED }
        }

    @Test
    fun keepsTheFormWhenTheNameIsTaken() =
        runTest {
            fields.refusal = CustomFieldError.NameTaken
            val viewModel = viewModel()
            val form = CustomFieldForm(name = "Stand", keywords = "Stand")
            viewModel.edit(form)

            viewModel.save()

            val state = viewModel.state.first { it.error != null }
            assertEquals(CustomFieldError.NameTaken, state.error)
            assertEquals(form, state.form)
        }

    @Test
    fun staysOpenWhenTheFieldCannotBeDeleted() =
        runTest {
            fields.storageRefusal = StorageError.NOT_ENOUGH_SPACE
            val viewModel = viewModel(fieldId = 1)

            viewModel.delete()

            assertEquals(CustomFieldError.Storage(StorageError.NOT_ENOUGH_SPACE), viewModel.state.value.error)
            assertEquals(CustomFieldState.Step.EDITING, viewModel.state.value.step)
        }

    @Test
    fun loadsAnExistingField() =
        runTest {
            val state = viewModel(fieldId = 1).state.first { !it.isLoading }

            assertEquals(CustomFieldForm(name = "Stand", keywords = "Stand, Box"), state.form)
        }
}
