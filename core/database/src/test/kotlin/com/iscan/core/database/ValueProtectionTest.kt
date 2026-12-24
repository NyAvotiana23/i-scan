package com.iscan.core.database

import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueOrigin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val READ = "01 23 45 67 89"
private const val TYPED = "01 23 45 67 80"
private const val OTHER = "02 98 76 54 32"

/** Nothing automatic can replace a manual value or bring back a removed one. */
class ValueProtectionTest {
    private val card = EditedDocument(Organization.FACES, "Boulangerie Martin\n$READ")

    private suspend fun EditedDocument.first(field: FieldRef) = values(field).first().id

    private suspend fun EditedDocument.removed() = sheet().removed.single().id

    @Test
    fun aChangedValueSurvivesTheSameReading() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.readAgain("Boulangerie Martin\n$READ")

            val value = card.values(PHONE).single()
            assertEquals(TYPED, value.value)
            assertEquals(ValueOrigin.MANUAL, value.origin)
            assertEquals(READ, value.original)
        }

    @Test
    fun aChangedValueSurvivesAnotherReadingAndNewValuesAreAdded() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }

            card.readAgain("Boulangerie Martin\n$OTHER")
            assertEquals(listOf(OTHER, TYPED), card.shown(PHONE))

            card.readAgain("")
            assertEquals(listOf(TYPED), card.shown(PHONE))
        }

    @Test
    fun aReadingThatFindsTheTypedValueDoesNotShowItTwice() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.readAgain("Tél. 01.23.45.67.80")

            assertEquals(listOf(TYPED), card.shown(PHONE))
        }

    @Test
    fun aRemovedAutomaticValueNeverComesBackByItself() =
        runTest {
            card.edit { remove(card.first(PHONE)) }

            listOf(READ, "Tél. 01.23.45.67.89", "+33 1 23 45 67 89").forEach {
                card.readAgain(it)
                assertEquals(it, emptyList<String>(), card.shown(PHONE))
            }
            card.readAgain("$READ\n$OTHER")
            assertEquals(listOf(OTHER), card.shown(PHONE))
        }

    @Test
    fun aRemovedValueStaysHiddenWhenThePhoneRegionChanges() =
        runTest {
            card.edit { remove(card.first(PHONE)) }
            card.rules = ReadingRules("IT", emptyList())

            assertEquals(emptyList<String>(), card.shown(PHONE))
        }

    @Test
    fun aRemovedManualValueHidesBothItselfAndTheOriginal() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.edit { remove(card.first(PHONE)) }
            card.readAgain("$READ\n$TYPED")

            assertEquals(emptyList<String>(), card.shown(PHONE))
        }

    @Test
    fun restoringGoesBackOneStepAtATime() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.edit { remove(card.first(PHONE)) }

            card.edit { restore(card.removed()) }
            assertEquals(listOf(TYPED), card.shown(PHONE))
            card.edit { restore(card.first(PHONE) as ValueId.Corrected) }

            val value = card.values(PHONE).single()
            assertEquals(READ, value.value)
            assertEquals(ValueOrigin.RULE, value.origin)
            assertTrue(card.sheet().removed.isEmpty())
        }

    @Test
    fun restoringAValueThatIsNoLongerReadKeepsItAsManual() =
        runTest {
            card.edit { remove(card.first(PHONE)) }
            card.readAgain("")

            card.edit { restore(card.removed()) }

            assertEquals(READ to ValueOrigin.MANUAL, card.values(PHONE).single().let { it.value to it.origin })
        }

    @Test
    fun addingARemovedValueShowsItAgainOnce() =
        runTest {
            card.edit { remove(card.first(PHONE)) }
            card.edit { add(null, PHONE, "01.23.45.67.89") }

            assertEquals(listOf("01.23.45.67.89"), card.shown(PHONE))
            assertTrue(card.sheet().removed.isEmpty())
        }

    @Test
    fun everyChangeCanBeCancelledInReverseOrder() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.edit { remove(card.first(PHONE)) }
            card.edit { restore(card.removed()) }
            card.edit { restore(card.first(PHONE) as ValueId.Corrected) }

            val seen =
                List(4) {
                    card.undo()
                    card.shown(PHONE)
                }

            assertEquals(listOf(listOf(TYPED), emptyList(), listOf(TYPED), listOf(READ)), seen)
            assertNull(card.undo())
            assertFalse(card.content().canUndo)
        }

    @Test
    fun cancellingOneValueLeavesTheOthers() =
        runTest {
            card.edit { change(card.first(PHONE), TYPED) }
            card.edit { add(null, EMAIL, "contact@martin.fr") }

            card.undo((card.first(PHONE) as ValueId.Corrected).correctionId)

            assertEquals(listOf(READ), card.shown(PHONE))
            assertEquals(listOf("contact@martin.fr"), card.shown(EMAIL))
        }

    @Test
    fun theProposedCompanyFollowsTheReadingUntilTheUserDecides() =
        runTest {
            val proposed = card.values(FieldRef.Company).single()
            assertEquals("Boulangerie Martin" to ValueOrigin.OCR, proposed.value to proposed.origin)
            assertTrue(proposed.needsReview)

            card.edit { confirm(proposed.id) }
            card.readAgain("Autre nom")

            val confirmed = card.values(FieldRef.Company).single()
            assertEquals("Boulangerie Martin" to ValueOrigin.MANUAL, confirmed.value to confirmed.origin)
            assertFalse(confirmed.needsReview)
            assertEquals("Autre nom", confirmed.original)
        }

    @Test
    fun aRemovedCompanyStaysEmptyWhateverIsRead() =
        runTest {
            card.edit { remove(card.first(FieldRef.Company)) }
            card.readAgain("Autre nom")

            assertEquals(emptyList<String>(), card.shown(FieldRef.Company))
        }

    @Test
    fun aDocumentInFacesHasOneCompanyAndAPageHasSeveral() =
        runTest {
            val book = EditedDocument(Organization.PAGES, "Alpha", "Beta")
            listOf("Un", "Deux").forEach { name ->
                card.edit { add(null, FieldRef.Company, name) }
                book.edit { add(2, FieldRef.Company, name) }
            }

            assertEquals(listOf("Deux"), card.shown(FieldRef.Company))
            assertEquals(emptyList<String>(), book.shown(FieldRef.Company, sheet = 0))
            assertEquals(listOf("Un", "Deux"), book.shown(FieldRef.Company, sheet = 1))
        }

    @Test
    fun aDoubtfulFormatIsOnlyAWarning() =
        runTest {
            card.edit { add(null, EMAIL, "martin(at)exemple") }

            assertTrue(card.values(EMAIL).single().isDoubtful)
        }

    @Test
    fun aValueThatNoLongerExistsIsRefused() =
        runTest {
            val old = card.first(PHONE)
            card.readAgain("")

            assertEquals(Outcome.Failure(CorrectionError.NotFound), card.tryEdit { change(old, TYPED) })
        }

    @Test
    fun theFreeFieldsKeepTheirNameAndOrder() =
        runTest {
            card.edit { add(null, FieldRef.Free("Hall"), "4") }
            card.edit { add(null, FieldRef.Free("Allée"), "B") }
            card.edit { rename(card.first(FieldRef.Free("Hall")) as ValueId.Corrected, "Pavillon") }

            val names = card.sheet().freeFields.map { (it.field as FieldRef.Free).name }
            assertEquals(listOf("Pavillon", "Allée"), names)
        }
}
