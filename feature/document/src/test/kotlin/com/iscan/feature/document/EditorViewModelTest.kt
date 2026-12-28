package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.model.FieldValues
import com.iscan.core.model.StorageError
import com.iscan.core.model.ValueId
import com.iscan.core.ui.testing.FakeContentRepository
import com.iscan.core.ui.testing.FakeDraftRepository
import com.iscan.core.ui.testing.MainDispatcherRule
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleContent
import com.iscan.core.ui.testing.sampleDocument
import com.iscan.core.ui.testing.sampleValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val IMAGE = 101L
private const val PART = 101L
private const val NEW_IMAGE = 999L

class EditorViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val document = sampleDocument(1, sampleCategory(1, "Carte"))
    private val contents = FakeContentRepository(sampleContent(document, "Menuiserie Dupond"))
    private val drafts = FakeDraftRepository()
    private val text = EditTarget.Text(PART, position = 0)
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
            assertEquals(mapOf("text:$PART:0" to "Menuiserie Dupont"), drafts.drafts)
            viewModel.save()

            assertTrue(viewModel.messages.first() is ContentMessage.Saved)
            assertEquals(listOf("correctText $IMAGE Menuiserie Dupont"), contents.calls)
            assertNull(viewModel.state.value)
            assertTrue(drafts.drafts.isEmpty())
        }

    @Test
    fun correctsOneLineAndKeepsTheOthers() =
        runTest {
            contents.correctText(IMAGE, "Menuiserie\nDupond\nLyon")
            contents.content.update { content -> content?.withOriginalText("Menuiserie\nDupond\nLyon") }
            contents.calls.clear()
            val viewModel = viewModel()
            viewModel.open(EditTarget.Line(text, index = 1))
            assertEquals(
                "Dupond",
                viewModel.state.value
                    ?.input
                    ?.value,
            )

            viewModel.type(EditInput("Dupont\nfils"))
            assertEquals(mapOf("line:$PART:0:1" to "Dupont\nfils"), drafts.drafts)
            viewModel.save()

            assertTrue(viewModel.messages.first() is ContentMessage.Saved)
            assertEquals(listOf("correctText $IMAGE Menuiserie\nDupont fils\nLyon"), contents.calls)
        }

    private fun DocumentContent.withOriginalText(text: String) =
        copy(parts = parts.map { part -> part.copy(images = part.images.map { it.copy(originalText = text) }) })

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

            assertTrue(viewModel.messages.first() is ContentMessage.Saved)
        }

    @Test
    fun saysThatADraftCannotBeKept() =
        runTest {
            drafts.refusal = StorageError.NOT_ENOUGH_SPACE
            val viewModel = viewModel()
            viewModel.open(text)

            viewModel.type(EditInput("Menuiserie Dupont"))

            assertEquals(true, viewModel.state.value?.isDraftLost)
            assertEquals(
                "Menuiserie Dupont",
                viewModel.state.value
                    ?.input
                    ?.value,
            )
        }

    @Test
    fun keepsTheDraftOfAFaceScannedAgain() =
        runTest {
            viewModel().apply {
                open(text)
                type(EditInput("Menuiserie Dupont"))
            }
            contents.content.update { content ->
                val part = checkNotNull(content).parts.single()
                content.copy(parts = listOf(part.copy(images = part.images.map { it.copy(imageId = NEW_IMAGE) })))
            }

            val restarted = viewModel()
            restarted.open(checkNotNull(restarted.unfinished.first { it != null }))
            restarted.save()

            assertTrue(restarted.messages.first() is ContentMessage.Saved)
            assertEquals(listOf("correctText $NEW_IMAGE Menuiserie Dupont"), contents.calls)
        }

    @Test
    fun keepsTheDraftOfAValueThatIsNoLongerFound() =
        runTest {
            val phone = FieldRef.BuiltIn(FieldType.PHONE)
            val target = EditTarget.Value(ValueId.Automatic(null, phone, "p", "01 23 45 67 89"), phone)
            viewModel().apply {
                open(target)
                type(EditInput("01 23 45 67 80"))
            }
            contents.content.update { content ->
                content?.copy(
                    sheets =
                        content.sheets.map { sheet ->
                            sheet.copy(fields = sheet.fields.map { it.copy(values = emptyList()) })
                        },
                )
            }

            val restarted = viewModel()
            assertEquals(target, restarted.unfinished.first { it != null })
            restarted.open(target)

            assertEquals(
                "01 23 45 67 80",
                restarted.state.value
                    ?.input
                    ?.value,
            )
        }

    @Test
    fun savingWithoutAChangeOnlyCloses() =
        runTest {
            val viewModel = viewModel()
            val company =
                EditTarget.Value(
                    ValueId.Automatic(null, FieldRef.Company, "", "Menuiserie Dupond"),
                    FieldRef.Company,
                )
            listOf(company, EditTarget.Label).forEach { target ->
                viewModel.open(target)
                viewModel.save()
                assertNull(viewModel.state.value)
            }
            assertTrue(contents.calls.isEmpty())

            // The first message is the one of the real change: nothing was announced before.
            viewModel.open(company)
            viewModel.type(EditInput("Menuiserie Dupont"))
            viewModel.save()
            assertEquals(
                ContentMessage.Saved(CorrectedElement.Action(contents.calls.single())),
                viewModel.messages.first(),
            )
        }

    @Test
    fun saysWhenThereWasNothingToChange() =
        runTest {
            contents.hasEffect = false
            val viewModel = viewModel()
            viewModel.open(text)
            viewModel.type(EditInput("Menuiserie Dupond "))

            viewModel.save()

            assertEquals(ContentMessage.Unchanged, viewModel.messages.first())
        }

    @Test
    fun savesTheNameAndTheValueOfAFreeFieldTogether() =
        runTest {
            val hall = FieldRef.Free("Hall")
            val id = ValueId.Corrected(7)
            contents.content.update { content ->
                content?.copy(
                    sheets =
                        content.sheets.map {
                            it.copy(freeFields = listOf(FieldValues(hall, null, listOf(sampleValue("4", id)))))
                        },
                )
            }
            val viewModel = viewModel()
            viewModel.open(EditTarget.Value(id, hall))
            viewModel.type(EditInput("5", name = "Pavillon"))

            viewModel.save()

            assertEquals(listOf("rename $id Pavillon 5"), contents.calls)
        }

    @Test
    fun chosenLinesReplaceTheValueOfAnOlderDraft() =
        runTest {
            drafts.drafts["free:$PART"] = "Stand\nA12"
            val viewModel = viewModel()

            viewModel.open(EditTarget.NewFreeField(PART), proposed = "B07")

            assertEquals(EditInput("B07", name = "Stand"), viewModel.state.value?.input)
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
