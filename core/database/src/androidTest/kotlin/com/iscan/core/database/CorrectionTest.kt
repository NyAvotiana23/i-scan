package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.Document
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldValue
import com.iscan.core.model.ImageContent
import com.iscan.core.model.LineRef
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PHONE_1 = "01 23 45 67 89"
private const val PHONE_2 = "02 98 76 54 32"

/** Corrections on a real database, through every event that computes the values again. */
@RunWith(AndroidJUnit4::class)
class CorrectionTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val reading get() = db.reading

    private suspend fun card() =
        db.scan(db.category("carte").id, "recto", "verso").also {
            reading.read(it, "B0ulangerie Martin\nTél : $PHONE_1", "$PHONE_2\nVerso")
        }

    private suspend fun book() =
        db
            .scan(
                db.category("livre").id,
                "p1",
                "p2",
            ).also {
                reading.read(it, "Salon 2026\n$PHONE_1", "Alpha\n$PHONE_1")
            }

    private suspend fun firstImageOf(id: Long): ImageContent {
        val part = reading.content(id).parts.first()
        return part.images.single()
    }

    private suspend fun phonesOf(id: Long): List<FieldValue> {
        val sheet = reading.content(id).sheets.single()
        return sheet.fields.first { it.field == PHONE }.values
    }

    private val Document.firstImage get() =
        parts
            .first()
            .images
            .first()
            .id

    @Test
    fun theCorrectedCompanyBecomesTheLabelEverywhere() =
        runTest {
            val card = card()
            assertEquals("B0ulangerie Martin", db.document(card.id).label)

            reading.values.addValue(card.id, null, FieldRef.Company, "Boulangerie Martin").value()
            reading.contents.rerunOcr(setOf(card.firstImage)).value()
            reading.read(card.firstImage, "B0u1angerie Martin")

            assertEquals("Boulangerie Martin", db.document(card.id).label)
            assertEquals(listOf("carte-001"), reading.find("boulangerie"))
            assertTrue(reading.contents.undo(card.id).value())
            assertEquals("B0u1angerie Martin", db.document(card.id).label)
        }

    @Test
    fun aRemovedCompanyLeavesTheFirstReadableLineAsLabel() =
        runTest {
            val card = card()
            reading.values.removeValue(card.id, reading.firstId(card.id, FieldRef.Company)).value()

            assertEquals(emptyList<String>(), reading.shown(card.id, FieldRef.Company))
            assertEquals("B0ulangerie Martin", db.document(card.id).label)
        }

    @Test
    fun aCorrectedTextFeedsTheRulesAndKeepsTheOriginal() =
        runTest {
            val card = card()

            reading.contents.correctText(card.firstImage, "Boulangerie Martin\nTél : 03 11 22 33 44").value()
            assertEquals(listOf("03 11 22 33 44", PHONE_2), reading.shown(card.id, PHONE))
            assertEquals("Boulangerie Martin", db.document(card.id).label)
            reading.read(card.firstImage, "Autre\n$PHONE_1")
            assertEquals(listOf("03 11 22 33 44", PHONE_2), reading.shown(card.id, PHONE))

            reading.contents.restoreText(card.firstImage).value()
            assertEquals(listOf(PHONE_1, PHONE_2), reading.shown(card.id, PHONE))
            assertTrue(reading.contents.undo(card.id, null).value())
            assertEquals("Boulangerie Martin", db.document(card.id).label)
            assertTrue(reading.contents.undo(card.id, CorrectedElement.Text(card.firstImage)).value())
            assertEquals("Autre", db.document(card.id).label)
        }

    @Test
    fun aFaceScannedAgainKeepsTheCorrectionsToReview() =
        runTest {
            val card = card()
            val changed = reading.firstId(card.id, PHONE)
            reading.values.changeValue(card.id, changed, "03 11 22 33 44").value()
            reading.contents.correctText(card.firstImage, "Texte corrigé\n04 11 22 33 44").value()

            db.documents.replacePart(card.parts.first().id, db.uris("new").single()).value()
            val image = firstImageOf(card.id)
            assertEquals("Texte corrigé\n04 11 22 33 44" to true, image.correctedText to image.needsReview)
            assertEquals(OcrStatus.PENDING, image.status)
            // The kept text gives its values without waiting for the new reading.
            assertEquals(listOf("04 11 22 33 44", PHONE_2, "03 11 22 33 44"), phonesOf(card.id).map { it.value })
            reading.read(image.imageId, "Nouveau\n$PHONE_1")

            val phone = phonesOf(card.id)
            assertEquals(listOf("04 11 22 33 44", PHONE_2, "03 11 22 33 44"), phone.map { it.value })
            assertTrue(phone.last().needsReview)
            reading.contents.confirmText(image.imageId).value()
            reading.values.confirmValue(card.id, phone.last().id).value()
            assertFalse(firstImageOf(card.id).needsReview)
            assertFalse(phonesOf(card.id).last().needsReview)
        }

    @Test
    fun aDeletedFaceLeavesItsCorrectionsOnTheDocument() =
        runTest {
            val card = card()
            reading.values.confirmValue(card.id, reading.firstId(card.id, PHONE)).value()

            db.documents.deletePart(card.parts.first().id).value()

            assertEquals(setOf(PHONE_1, PHONE_2), reading.shown(card.id, PHONE).toSet())
            assertEquals("Verso", db.document(card.id).label)
        }

    @Test
    fun linesBecomeAValue() =
        runTest {
            val card = card()
            val lines = setOf(LineRef(card.firstImage, 0, 1), LineRef(card.firstImage, 0, 0))

            reading.values.useLines(card.id, lines, FieldRef.Company).value()
            reading.values.useLines(card.id, setOf(LineRef(card.firstImage, 0, 1)), PHONE).value()

            assertEquals(listOf("B0ulangerie Martin Tél : $PHONE_1"), reading.shown(card.id, FieldRef.Company))
            assertEquals(listOf(PHONE_1, PHONE_2), reading.shown(card.id, PHONE))
            val missing = reading.values.useLines(card.id, setOf(LineRef(card.firstImage, 0, 9)), PHONE)
            assertEquals(Outcome.Failure(CorrectionError.NotFound), missing)
        }

    @Test
    fun theLabelOfABookIsTypedSeparately() =
        runTest {
            val book = book()
            reading.values.addValue(book.id, book.parts.last().id, FieldRef.Company, "Alpha SARL").value()
            assertEquals("Salon 2026", db.document(book.id).label)
            assertNull(reading.contents.setLabel(book.id, "Salon 2026 ").value())
            assertFalse(reading.content(book.id).isLabelManual)

            reading.contents.setLabel(book.id, "Salon de l'habitat").value()
            reading.read(book.firstImage, "Autre")
            assertEquals("Salon de l'habitat", db.document(book.id).label)
            reading.contents.setLabel(book.id, null).value()
            assertEquals("Autre", db.document(book.id).label)

            val refused = reading.contents.setLabel(card().id, "x")
            assertEquals(Outcome.Failure(CorrectionError.LabelFollowsCompany), refused)
        }

    @Test
    fun changingTheCategoryKeepsEveryCorrection() =
        runTest {
            val card = card()
            reading.values.addValue(card.id, null, FieldRef.Company, "Martin").value()
            reading.values.removeValue(card.id, reading.firstId(card.id, PHONE)).value()
            reading.values.addValue(card.id, null, FieldRef.Free("Hall"), "4").value()

            db.documents.changeCategory(setOf(card.id), db.category("livre").id).value()
            assertEquals("Martin", db.document(card.id).label)
            assertEquals(listOf("Martin"), reading.shown(card.id, FieldRef.Company, sheet = 0))
            assertEquals(emptyList<String>(), reading.shown(card.id, PHONE, sheet = 0))
            reading.values.addValue(card.id, card.parts.last().id, FieldRef.Company, "Beta").value()

            db.documents.changeCategory(setOf(card.id), db.category("carte").id).value()
            assertEquals(listOf("Martin"), reading.shown(card.id, FieldRef.Company))
            assertEquals(listOf("Beta"), reading.shown(card.id, FieldRef.Free("Entreprise 2")))
            assertEquals(listOf("4"), reading.shown(card.id, FieldRef.Free("Hall")))
            assertEquals(listOf(PHONE_2), reading.shown(card.id, PHONE))
        }

    @Test
    fun correctionsAndDraftsSurviveARestart() =
        runTest {
            val card = card()
            reading.values.removeValue(card.id, reading.firstId(card.id, PHONE)).value()
            reading.drafts.save(card.id, "company", "Boulang")
            db.restart()

            val removed =
                reading
                    .content(card.id)
                    .sheets
                    .single()
                    .removed
                    .single()
            assertEquals(PHONE_1, removed.value)
            assertEquals(mapOf("company" to "Boulang"), reading.drafts.load(card.id))
            reading.drafts.save(card.id, "company", null)
            assertTrue(reading.drafts.load(card.id).isEmpty())
            reading.values.restoreValue(card.id, removed.id).value()
            assertEquals(listOf(PHONE_1, PHONE_2), reading.shown(card.id, PHONE))
            assertNull(
                reading
                    .content(card.id)
                    .sheets
                    .single()
                    .removed
                    .firstOrNull(),
            )
        }

    @Test
    fun aRenamedFieldIsCancelledAtOnce() =
        runTest {
            val card = card()
            val hall = FieldRef.Free("Hall")
            reading.values.addValue(card.id, null, hall, "4").value()
            reading.values.addValue(card.id, null, hall, "5").value()
            val id = reading.firstId(card.id, hall) as ValueId.Corrected

            val renamed = reading.values.renameFreeField(card.id, id, "Pavillon", "40").value()
            assertEquals(listOf("40", "5"), reading.shown(card.id, FieldRef.Free("Pavillon")))
            // Something else was done since: only the announced action is cancelled.
            reading.values.addValue(card.id, null, FieldRef.Company, "Martin").value()
            assertTrue(reading.contents.undo(card.id, renamed).value())
            assertEquals(listOf("Martin"), reading.shown(card.id, FieldRef.Company))

            assertEquals(listOf("4", "5"), reading.shown(card.id, hall))
        }

    @Test
    fun aStaleValueOfAnotherDocumentIsRefused() =
        runTest {
            val first = card()
            val second = card()
            reading.values.confirmValue(first.id, reading.firstId(first.id, PHONE)).value()
            val id = reading.firstId(first.id, PHONE) as ValueId.Corrected

            assertEquals(Outcome.Failure(CorrectionError.NotFound), reading.values.removeValue(second.id, id))
        }
}
