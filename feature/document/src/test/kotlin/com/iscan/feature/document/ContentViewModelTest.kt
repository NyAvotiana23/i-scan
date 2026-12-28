package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.LineRef
import com.iscan.core.ui.testing.FakeContentRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleContent
import com.iscan.core.ui.testing.sampleDocument
import com.iscan.core.ui.testing.sampleLines
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val IMAGE = 101L

class ContentViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val document = sampleDocument(1, sampleCategory(1, "Carte"))
    private val contents =
        FakeContentRepository(
            sampleContent(document, "Menuiserie\nDupont"),
            mapOf(IMAGE to sampleLines("Menuiserie", "Dupont", "01 23 45 67 89")),
        )
    private val viewModel =
        ContentViewModel(SavedStateHandle(mapOf(DOCUMENT_ID to document.id)), contents, contents)

    private suspend fun stateWhen(predicate: (ContentState) -> Boolean) = viewModel.state.first(predicate)

    @Test
    fun joinsTheChosenLinesInReadingOrder() =
        runTest {
            viewModel.showImage(IMAGE)
            viewModel.toggle(LineRef(IMAGE, 0, 1))
            viewModel.toggle(LineRef(IMAGE, 0, 0))
            assertEquals("Menuiserie Dupont", stateWhen { it.lines.selection.size == 2 }.lines.selectedText)

            viewModel.useSelection(FieldRef.Company)

            assertTrue(viewModel.messages.first() is ContentMessage.Saved)
            assertEquals("Menuiserie Dupont", stateWhen { it.lines.selection.isEmpty() }.content?.label)
        }

    @Test
    fun keepsTheSelectionWhenItIsRefused() =
        runTest {
            viewModel.showImage(IMAGE)
            viewModel.toggle(LineRef(IMAGE, 0, 1))
            contents.refusal = CorrectionError.EmptyValue

            viewModel.useSelection(FieldRef.Company)

            assertEquals(ContentMessage.Refused(CorrectionError.EmptyValue), viewModel.messages.first())
            assertEquals(1, stateWhen { it.lines.lines.isNotEmpty() }.lines.selection.size)
        }

    @Test
    fun forgetsTheSelectionOfAnotherImage() =
        runTest {
            viewModel.showImage(IMAGE)
            viewModel.toggle(LineRef(IMAGE, 0, 1))

            viewModel.showImage(IMAGE + 1)

            assertEquals(emptySet<LineRef>(), stateWhen { it.lines.imageId == IMAGE + 1 }.lines.selection)
        }

    @Test
    fun forgetsTheSelectionWhenTheImageIsReadAgain() =
        runTest {
            viewModel.showImage(IMAGE)
            viewModel.toggle(LineRef(IMAGE, 0, 1))
            stateWhen { it.lines.lines.size == 3 && it.lines.selection.size == 1 }

            contents.lines.update { mapOf(IMAGE to sampleLines("Autre", "Texte")) }

            // Lines and selection come from two flows: they do not always change in the same state.
            stateWhen { it.lines.lines.size == 2 && it.lines.selection.isEmpty() }
        }

    @Test
    fun showsTheCorrectedLinesAndEditsOneOrAll() =
        runTest {
            val text = EditTarget.Text(partId = 101, position = 0)
            contents.lines.value = mapOf(IMAGE to sampleLines("Menuiserie", "Dupont"))
            contents.correctText(IMAGE, "Menuiserie\nDurand")
            viewModel.showImage(IMAGE)
            viewModel.toggle(LineRef(IMAGE, 0, 1))

            val one = stateWhen { it.lines.isEditable && it.lines.selection.size == 1 }.lines
            assertEquals("Durand", one.selectedText)
            assertEquals(setOf(LineRef(IMAGE, 0, 1)), one.manual)
            assertEquals(EditTarget.Line(text, 1), one.editTarget(text))

            viewModel.toggle(LineRef(IMAGE, 0, 0))
            assertEquals(text, stateWhen { it.lines.selection.size == 2 }.lines.editTarget(text))

            // With one more line, nothing tells which is which: the text is corrected as a whole.
            contents.correctText(IMAGE, "Menuiserie\nDurand\nLyon")
            viewModel.toggle(LineRef(IMAGE, 0, 0))
            val moved = stateWhen { !it.lines.isEditable && it.lines.selection.size == 1 }.lines
            assertEquals("Dupont", moved.selectedText)
            assertEquals(text, moved.editTarget(text))
        }

    @Test
    fun saysThatThereIsNothingToUndo() =
        runTest {
            viewModel.correct(Correction.Undo())

            assertEquals(ContentMessage.NothingToUndo, viewModel.messages.first())
        }
}
