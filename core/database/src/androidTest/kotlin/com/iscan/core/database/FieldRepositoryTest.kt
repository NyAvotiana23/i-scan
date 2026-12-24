package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FieldRepositoryTest {
    @get:Rule
    internal val db = DatabaseRule()
    private val reading get() = db.reading
    private val stand = CustomFieldDefinition.Keywords(listOf("Stand", "N° de stand"))

    @Test
    fun aNewFieldReachesTheOldDocumentsOnRequest() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            reading.read(card, "Alpha\nStand B12")
            assertEquals(Outcome.Success(listOf("B12")), reading.fields.preview(card.id, stand))
            val field = FieldRef.Custom(reading.fields.create("Stand", stand).value())
            assertEquals(emptyList<String>(), reading.shown(card.id, field))

            reading.fields.reapplyToDocuments()
            assertEquals(
                1,
                reading.fields
                    .observeReapply()
                    .first()
                    ?.total,
            )
            reading.extractAll()

            assertNull(reading.fields.observeReapply().first())
            assertEquals(listOf("B12"), reading.shown(card.id, field))
        }

    @Test
    fun reapplyingNeverTouchesTheCorrections() =
        runTest {
            val field = FieldRef.Custom(reading.fields.create("Stand", stand).value())
            val card = db.scan(db.category("carte").id, "a", "b")
            reading.read(card, "Stand B12", "Stand C3")
            reading.values.changeValue(card.id, reading.firstId(card.id, field), "B 12").value()
            val second =
                reading
                    .content(card.id)
                    .sheets
                    .single()
                    .fields
                    .first { it.field == field }
                    .values
                    .last()
            reading.values.removeValue(card.id, second.id).value()

            reading.fields.reapplyToDocuments()
            reading.extractAll()

            assertEquals(listOf("B 12"), reading.shown(card.id, field))
        }

    @Test
    fun aFieldTurnedOffOnlyShowsWhatTheUserTyped() =
        runTest {
            val category = db.category("carte").id
            val card = db.scan(category, "a")
            reading.read(card, "Alpha\n01 23 45 67 89")

            reading.fields.setEnabled(category, PHONE, isEnabled = false)
            assertEquals(setOf<FieldRef>(PHONE), reading.fields.observeDisabledFields(category).first())
            assertEquals(emptyList<String>(), reading.shown(card.id, PHONE))
            reading.values.addValue(card.id, null, PHONE, "02 98 76 54 32").value()
            assertEquals(listOf("02 98 76 54 32"), reading.shown(card.id, PHONE))

            reading.fields.setEnabled(category, PHONE, isEnabled = true)
            assertEquals(listOf("01 23 45 67 89", "02 98 76 54 32"), reading.shown(card.id, PHONE))
        }

    @Test
    fun aFreeFieldBecomesPersonalAndBack() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            reading.values.addValue(card.id, null, FieldRef.Free("Hall"), "4").value()

            val id = reading.values.convertFreeField(card.id, "Hall").value()
            assertEquals(listOf("4"), reading.shown(card.id, FieldRef.Custom(id)))
            assertEquals(emptyList<String>(), reading.shown(card.id, FieldRef.Free("Hall")))

            reading.fields.delete(id)
            assertEquals(listOf("4"), reading.shown(card.id, FieldRef.Free("Hall")))
        }

    @Test
    fun refusesBadFields() =
        runTest {
            val id = reading.fields.create("Stand", stand).value()
            val refused =
                listOf(
                    reading.fields.create(" ", stand),
                    reading.fields.create("STAND", stand),
                    reading.fields.create("Vide", CustomFieldDefinition.Keywords(listOf(" "))),
                    reading.fields.update(id + 1, "Autre", stand),
                ).map { (it as Outcome.Failure).error }
            assertEquals(
                listOf(
                    CustomFieldError.NameBlank,
                    CustomFieldError.NameTaken,
                    CustomFieldError.NoKeyword,
                    CustomFieldError.NotFound,
                ),
                refused,
            )
            val invalid = reading.fields.create("Regex", CustomFieldDefinition.Expression("(a"))
            assertEquals(true, (invalid as Outcome.Failure).error is CustomFieldError.InvalidExpression)
            reading.fields.update(id, "Stand", CustomFieldDefinition.Expression("[A-Z][0-9]+")).value()
            assertEquals(
                listOf("stand"),
                reading.fields
                    .observeCustomFields()
                    .first()
                    .map { it.key },
            )
        }

    @Test
    fun cancellingNeverBringsBackADeletedField() =
        runTest {
            val card = db.scan(db.category("carte").id, "a")
            val id = reading.fields.create("Stand", stand).value()
            reading.values.addValue(card.id, null, FieldRef.Custom(id), "B12").value()
            val value = reading.firstId(card.id, FieldRef.Custom(id)) as ValueId.Corrected
            reading.contents.undo(card.id, CorrectedElement.Value(value)).value()
            reading.values.addValue(card.id, null, FieldRef.Custom(id), "C3").value()
            reading.values.removeValue(card.id, reading.firstId(card.id, FieldRef.Custom(id))).value()

            reading.fields.delete(id).value()

            assertEquals(false, reading.contents.undo(card.id).value())
            assertEquals(emptyList<String>(), reading.shown(card.id, FieldRef.Free("Stand")))
        }

    @Test
    fun theSearchFollowsTheFields() =
        runTest {
            val category = db.category("carte").id
            val card = db.scan(category, "a")
            reading.read(card, "Alpha 0123456789")
            reading.values.addValue(card.id, null, FieldRef.Free("Hall"), "Quatre").value()
            assertEquals(listOf("carte-001"), reading.find("01 23 45 67 89"))

            reading.fields.setEnabled(category, PHONE, isEnabled = false).value()
            reading.extractAll()
            assertEquals(emptyList<String>(), reading.find("01 23 45 67 89"))
            reading.fields.setEnabled(category, PHONE, isEnabled = true).value()
            reading.extractAll()
            assertEquals(listOf("carte-001"), reading.find("01 23 45 67 89"))

            val id = reading.values.convertFreeField(card.id, "Hall").value()
            assertEquals(emptyList<String>(), reading.find("hall"))
            reading.fields.delete(id).value()
            assertEquals(listOf("carte-001"), reading.find("hall quatre"))
        }
}
