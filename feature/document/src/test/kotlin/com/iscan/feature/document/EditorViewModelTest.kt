package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.ui.testing.FakeContentRepository
import com.iscan.core.ui.testing.FakeDraftRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleContent
import com.iscan.core.ui.testing.sampleDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val IMAGE = 101L
private const val PART = 101L

class EditorViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val document = sampleDocument(1, sampleCategory(1, "Carte"))
    private val contents = FakeContentRepository(sampleContent(document, "Menuiserie Dupond"))
    private val drafts = FakeDraftRepository()
    private val text = EditTarget.Text(IMAGE)
    private val newPhone = EditTarget.NewValue(PART, FieldRef.BuiltIn(FieldType.PHONE))

    private fun viewModel() =
        EditorViewModel(SavedStateHandle(mapOf(DOCUMENT_ID to document.id)), contents, contents, drafts)

    @Test
    fun savesACorrectedTextAndForgetsItsDraft() =
        runTest {
            val viewModel = viewModel()
            viewModel.open(text)
            assertEquals(
                "Menuiserie Dupond",
                viewModel.state.value
                    ?.input
                    ?.value,
            )

            viewModel.type(EditInput("Menuiserie Dupont"))
            assertEquals(mapOf("text:$IMAGE" to "Menuiserie Dupont"), drafts.drafts)
            viewModel.save()

            assertEquals(ContentMessage.Saved, viewModel.messages.first())
            assertEquals(listOf("correctText $IMAGE Menuiserie Dupont"), contents.calls)
            assertNull(viewModel.state.value)
            assertTrue(drafts.drafts.isEmpty())
        }

    @Test
    fun findsAnInterruptedTypingAgainAfterARestart() =
        runTest {
            viewModel().apply {
                open(EditTarget.NewFreeField(PART))
                type(EditInput("A12", name = "Stand"))
            }

            val restarted = viewModel()
            val target = checkNotNull(restarted.unfinished.first { it != null })
            restarted.open(target)

            assertEquals(EditTarget.NewFreeField(PART), target)
            assertEquals(EditInput("A12", name = "Stand"), restarted.state.value?.input)
        }

    @Test
    fun keepsWhatWasTypedWhenItIsRefused() =
        runTest {
            contents.refusal = CorrectionError.NotFound
            val viewModel = viewModel()
            viewModel.open(newPhone)
            viewModel.type(EditInput("01 23"))

            viewModel.save()

            assertEquals(CorrectionError.NotFound, viewModel.state.value?.error)
            assertEquals(
                "01 23",
                viewModel.state.value
                    ?.input
                    ?.value,
            )
            assertEquals(1, drafts.drafts.size)
        }

    @Test
    fun warnsAboutAFormatWithoutPreventingToSave() =
        runTest {
            contents.doubtfulValues = setOf("01 23")
            val viewModel = viewModel()
            viewModel.open(newPhone, proposed = "01 23")
            assertEquals(true, viewModel.state.value?.isDoubtful)

            viewModel.save()

            assertEquals(ContentMessage.Saved, viewModel.messages.first())
        }

    @Test
    fun discardingForgetsTheDraft() =
        runTest {
            val viewModel = viewModel()
            viewModel.open(text)
            viewModel.type(EditInput("Autre"))

            viewModel.discard(text)

            assertNull(viewModel.state.value)
            assertTrue(drafts.drafts.isEmpty())
            assertTrue(contents.calls.isEmpty())
        }
}
