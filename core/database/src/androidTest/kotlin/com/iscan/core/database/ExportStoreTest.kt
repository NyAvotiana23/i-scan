package com.iscan.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportedDocument
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Organization
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
internal class ExportStoreTest {
    @get:Rule
    val rule = DatabaseRule()

    private val store get() = rule.exports

    @Test
    fun countsWhatEachChoiceHolds() =
        runBlocking {
            val flyer = rule.category("flyer")
            val book = rule.category("livre")
            val second = rule.scan(book.id, "a", "b", "c")
            val first = rule.scan(flyer.id, "d", "e")
            rule.reading.read(first, "Été", "")

            val all = store.observeContents(ExportScope.All).first()

            // By category, not by date. The pages of a book are not faces.
            assertEquals(listOf(first.id, second.id), all.documentIds)
            assertEquals(setOf(flyer.id, book.id), all.categoryIds)
            assertEquals(5, all.imageCount)
            assertEquals(2, all.maxFaces)
            assertEquals(5L, all.textBytes)
            assertEquals(1, all.unreadCount)
            assertEquals(rule.imageFiles().sumOf { it.length() }, store.imageBytes(all.documentIds))
            assertEquals(listOf(second.id), idsOf(ExportScope.Categories(setOf(book.id))))
            assertEquals(listOf(first.id), idsOf(ExportScope.Selection(setOf(first.id, 99))))
            val today = first.addedAt.toLocalDate()
            assertEquals(all.documentIds, idsOf(ExportScope.Period(today, today)))
            assertEquals(emptyList<Long>(), idsOf(ExportScope.Period(null, today.minusDays(1))))
            assertEquals(emptyList<Long>(), idsOf(ExportScope.Period(LocalDate.MAX, null)))
        }

    @Test
    fun readsEachDocumentWithWhatTheEngineGave() =
        runBlocking {
            val salon = rule.createCategory("Salon", Organization.PAGES)
            val document = rule.scan(salon, "a", "b")
            rule.reading.read(document, "Menuiserie Dupont\n01 23 45 67 89", "")
            rule.reading.contents
                .setLabel(document.id, "Habitat")
                .value()

            val exported = store.documents(listOf(document.id)).toList().single()

            assertEquals("Habitat", exported.document.label)
            assertNotNull(exported.labelCorrectedAt)
            val (first, second) = exported.document.parts.map { it.images.single().id }
            assertEquals(
                listOf("Menuiserie Dupont", "01 23 45 67 89"),
                exported.readings
                    .getValue(first)
                    .lines
                    .map { it.text },
            )
            assertEquals("test", exported.readings.getValue(second).engine)
            assertEquals(mapOf<FieldRef, List<String>>(PHONE to listOf("01 23 45 67 89")), exported.originalValues())
        }

    @Test
    fun hasNoLabelDateInFacesAndRefusesADeletedDocument() =
        runBlocking {
            val document = rule.scan(rule.category("flyer").id, "a")
            assertNull(store.documents(listOf(document.id)).first().labelCorrectedAt)
            rule.documents.delete(setOf(document.id)).value()

            assertThrows(IllegalStateException::class.java) {
                runBlocking { store.documents(listOf(document.id)).toList() }
            }
            Unit
        }

    @Test
    fun givesTheTagsWithTheirParents() =
        runBlocking {
            val tags = RoomTagRepository(rule.database)
            val document = rule.scan(rule.category("flyer").id, "a")
            val salons = tags.create("Salons").value()
            val lyon = tags.create("Lyon", salons).value()
            val clients = tags.create("Clients").value()
            listOf(lyon, clients).forEach { tags.assign(setOf(document.id), it, isAssigned = true).value() }

            val exported = store.documents(listOf(document.id)).first()

            assertEquals(listOf("Clients", "Salons › Lyon"), exported.tags)
        }

    @Test
    fun findsTheFieldsTypedByTheUser() =
        runBlocking {
            val document = rule.scan(rule.category("flyer").id, "a")
            val other = rule.scan(rule.category("flyer").id, "b")
            rule.reading.read(document, "Menuiserie Dupont\n01 23 45 67 89")
            assertEquals(emptySet<FieldRef>(), store.manualFields(listOf(document.id)))

            val values = rule.reading.values
            values.addValue(document.id, null, FieldRef.Free("Stand"), "B12").value()
            val exported = store.documents(listOf(document.id)).first()
            val sheet = exported.content.sheets.single()
            val phone = sheet.fields.first { it.field == PHONE }
            values.removeValue(document.id, phone.values.single().id).value()

            // Removing what the engine read is not a value.
            assertEquals(setOf<FieldRef>(FieldRef.Free("Stand")), store.manualFields(listOf(document.id, other.id)))
            assertEquals(emptySet<FieldRef>(), store.manualFields(listOf(other.id)))
        }

    private suspend fun idsOf(scope: ExportScope) = store.observeContents(scope).first().documentIds

    private fun ExportedDocument.originalValues() = content.parts.first().originalValues
}
