package com.iscan.core.database

import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

private const val READ = "01 23 45 67 89"
private const val TYPED = "01 23 45 67 80"
private const val OTHER = "02 98 76 54 32"

/** What the user decides counts, whatever the application read or saved meanwhile. */
class ValueDecisionTest {
    private val card = EditedDocument(Organization.FACES, "Boulangerie Martin\n$READ")

    private val hall = FieldRef.Free("Hall")

    private suspend fun EditedDocument.first(field: FieldRef) = values(field).first().id

    @Test
    fun aDecisionCountsEvenIfTheTextWasReadAgainMeanwhile() =
        runTest {
            val old = card.first(PHONE)
            card.readAgain("")

            card.edit { change(old, TYPED) }
            assertEquals(listOf(TYPED), card.shown(PHONE))
            card.readAgain(READ)
            assertEquals(listOf(TYPED), card.shown(PHONE))

            // The same screen, still open, changes its mind.
            card.edit { change(old, OTHER) }
            assertEquals(listOf(OTHER), card.shown(PHONE))
        }

    @Test
    fun confirmingKeepsWhatTheUserSaw() =
        runTest {
            val company = card.first(FieldRef.Company)
            val phone = card.first(PHONE)
            card.readAgain("Autre nom\n$OTHER")

            card.edit { confirm(company) }
            card.edit { confirm(phone) }

            assertEquals(listOf("Boulangerie Martin"), card.shown(FieldRef.Company))
            assertEquals(listOf(OTHER, READ), card.shown(PHONE))
        }

    @Test
    fun aValueOfAPageThatNoLongerExistsIsRefused() =
        runTest {
            val book = EditedDocument(Organization.PAGES, READ, OTHER)
            val old = book.values(PHONE, sheet = 1).single().id
            book.readAgain(READ)

            assertEquals(Outcome.Failure(CorrectionError.NotFound), book.tryEdit { change(old, TYPED) })
        }

    @Test
    fun changingAValueIntoAnotherOneDoesNotRepeatIt() =
        runTest {
            card.edit { add(null, PHONE, TYPED) }
            card.edit { change(card.first(PHONE), "01.23.45.67.80") }
            assertEquals(listOf(TYPED), card.shown(PHONE))

            card.edit { add(null, PHONE, OTHER) }
            card.edit { change(card.values(PHONE).last().id, TYPED) }
            assertEquals(listOf(TYPED), card.shown(PHONE))
        }

    @Test
    fun renamingAFreeFieldRenamesAllItsValues() =
        runTest {
            card.edit { add(null, FieldRef.Free("Hall"), "4") }
            card.edit { add(null, FieldRef.Free("Hall"), "5") }

            card.edit { rename(card.first(FieldRef.Free("Hall")) as ValueId.Corrected, "Pavillon", "4") }

            assertEquals(listOf("4", "5"), card.shown(FieldRef.Free("Pavillon")))
            assertEquals(1, card.sheet().freeFields.size)
        }

    @Test
    fun aRenamedFieldIsCancelledAtOnceWithItsNewValue() =
        runTest {
            card.edit { add(null, hall, "4") }
            card.edit { add(null, hall, "5") }

            card.edit { rename(card.first(hall) as ValueId.Corrected, "Pavillon", "40") }
            assertEquals(listOf("40", "5"), card.shown(FieldRef.Free("Pavillon")))

            // From the menu of the other value: it is the same action.
            card.undo((card.values(FieldRef.Free("Pavillon")).last().id as ValueId.Corrected).correctionId)

            assertEquals(listOf("4", "5"), card.shown(hall))
            assertEquals(1, card.sheet().freeFields.size)
        }

    @Test
    fun cancellingANameKeepsTheValueChangedSince() =
        runTest {
            card.edit { add(null, hall, "4") }
            card.edit { add(null, hall, "5") }
            val (first, second) = card.values(hall).map { it.id as ValueId.Corrected }
            card.edit { rename(first, "Pavillon", "4") }
            card.edit { change(second, "50") }

            card.undo(first.correctionId)
            assertEquals(listOf("4", "50"), card.shown(hall))

            card.undo(second.correctionId)
            assertEquals(listOf("4", "5"), card.shown(hall))
        }

    @Test
    fun savingTheSameThingIsNotAChange() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.edit { change(card.first(PHONE), TYPED) }
            card.edit { confirm(card.first(PHONE)) }

            card.undo()

            assertEquals(listOf(READ), card.shown(PHONE))
            assertFalse(card.content().canUndo)
        }

    @Test
    fun theOriginalValuesOfEachFaceStayAvailable() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }

            val face = card.content().parts.single()

            assertEquals(mapOf<FieldRef, List<String>>(PHONE to listOf(READ)), face.originalValues)
        }
}
