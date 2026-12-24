package com.iscan.core.export

import com.iscan.core.model.DocumentContent
import com.iscan.core.model.ExportedDocument
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldValue
import com.iscan.core.model.FieldValues
import com.iscan.core.model.ImageReading
import com.iscan.core.model.Organization
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.RemovedValue
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueOrigin
import com.iscan.core.ui.testing.sampleCategory
import com.iscan.core.ui.testing.sampleContent
import com.iscan.core.ui.testing.sampleDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

private val CORRECTED_AT = Instant.parse("2026-12-06T08:00:00Z")

class DocumentMappingTest {
    private val flyers = sampleCategory(1, "Flyer")
    private val document = sampleDocument(1, flyers).copy(label = "Boulangerie Martin & Fils")
    private val read =
        sampleContent(document, "Boulangerie Martln").let { content ->
            val original = mapOf<FieldRef, List<String>>(PHONE to listOf("01 23 45 67 89"))
            content.copy(parts = content.parts.map { it.copy(originalValues = original) })
        }

    private fun export(content: DocumentContent) = ExportedDocument(document, content, emptyMap(), null).toExport(40)

    private fun DocumentContent.with(sheet: FieldSheet) = copy(sheets = listOf(sheet), correctedAt = CORRECTED_AT)

    private fun manual(value: String) =
        FieldValue(ValueId.Corrected(1), value, ValueOrigin.MANUAL, false, false, original = null, sourcePartId = null)

    @Test
    fun `takes its names from the corrected label`() {
        val exported = export(read)

        assertEquals("boulangerie-martin-fils", exported.label)
        assertEquals("20261205_flyer-001_boulangerie-martin-fils", exported.name)
        val image =
            exported.parts
                .single()
                .images
                .single()
        assertEquals("20261205_flyer-001_boulangerie-martin-fils_face-1_image-1.jpg", image.fileName)
    }

    @Test
    fun `has no correction when nothing was corrected`() {
        val exported = export(read)

        assertEquals(emptyMap<FieldRef, List<ExportValue>>(), exported.edits.fields)
        assertNull(exported.edits.modifiedAt)
        assertEquals(listOf("01 23 45 67 89"), exported.parts.single().fields[PHONE])
    }

    @Test
    fun `gives the values of the user to the document in faces`() {
        val sheet = read.sheets.single()
        val emails = FieldValues(EMAIL, null, listOf(manual("a@b.fr")))
        val exported =
            export(
                read.with(
                    sheet.copy(
                        companies = listOf(manual("Boulangerie Martin")),
                        fields =
                            sheet.fields.map {
                                if (it.field ==
                                    EMAIL
                                ) {
                                    it.copy(values = listOf(manual("a@b.fr")))
                                } else {
                                    it
                                }
                            },
                        freeFields =
                            listOf(
                                FieldValues(FieldRef.Free("Hall"), null, listOf(manual("4"), manual("5"))),
                            ),
                    ),
                ),
            )

        val edits = exported.edits
        assertEquals(listOf(ExportCompany("Boulangerie Martin", ValueOrigin.MANUAL, toVerify = false)), edits.companies)
        assertEquals(mapOf<FieldRef, Any>(EMAIL to listOf(ExportValue("a@b.fr", ValueOrigin.MANUAL))), edits.fields)
        assertEquals(listOf(ExportFreeField("Hall", "4"), ExportFreeField("Hall", "5")), edits.freeFields)
        assertEquals(CORRECTED_AT, edits.modifiedAt?.toInstant())
    }

    @Test
    fun `a removed value is a correction and stays among the original ones`() {
        val sheet = read.sheets.single()
        val removed = RemovedValue(ValueId.Corrected(1), PHONE, "01 23 45 67 89")
        val emptied = sheet.fields.map { it.copy(values = emptyList()) }
        val exported = export(read.with(sheet.copy(fields = emptied, removed = listOf(removed))))

        assertEquals(mapOf<FieldRef, List<ExportValue>>(PHONE to emptyList()), exported.edits.fields)
        assertEquals(listOf("01 23 45 67 89"), exported.parts.single().fields[PHONE])
        assertEquals(CORRECTED_AT, exported.edits.modifiedAt?.toInstant())
    }

    @Test
    fun `gives the corrections of a book to its pages`() {
        val category = flyers.copy(settings = flyers.settings.copy(organization = Organization.PAGES))
        val book = document.copy(category = category)
        val part = read.parts.single().copy(correctedAt = CORRECTED_AT)
        val sheet = read.sheets.single().copy(partId = part.partId, companies = listOf(manual("Un"), manual("Deux")))
        val content = read.copy(parts = listOf(part), sheets = listOf(sheet), correctedAt = CORRECTED_AT)

        val exported = ExportedDocument(book, content, emptyMap(), CORRECTED_AT).toExport(40)

        assertEquals(CORRECTED_AT, exported.labelModifiedAt?.toInstant())
        assertEquals(ExportEdits(), exported.edits)
        val edits = exported.parts.single().edits
        assertEquals(listOf("Un", "Deux"), edits.companies.map { it.name })
        assertEquals(CORRECTED_AT, edits.modifiedAt?.toInstant())
    }

    @Test
    fun `a block surrounds its lines`() {
        val lines =
            listOf(
                TextLine(0, 0, "Un", 0.5f, RelativeBox(0.25f, 0.25f, 0.25f, 0.125f)),
                TextLine(0, 1, "Deux", 1f, RelativeBox(0.125f, 0.5f, 0.25f, 0.125f)),
            )
        val image =
            document.parts
                .single()
                .images
                .single()
        val readings = mapOf(image.id to ImageReading("test", CORRECTED_AT, lines))

        val exported = ExportedDocument(document, read, readings, null).toExport(40)

        val block =
            exported.parts
                .single()
                .images
                .single()
                .ocr.blocks
                .single()
        assertEquals(ExportBlock("Un\nDeux", 0.75f, x = 0.125f, y = 0.25f, width = 0.375f, height = 0.375f), block)
    }
}
