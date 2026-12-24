package com.iscan.core.export

import org.junit.Assert.assertThrows
import org.junit.Test

class ExportDocumentTest {
    private val edits = ExportEdits(companies = listOf(company("Alpha")), modifiedAt = ADDED_AT)

    @Test
    fun `refuses names that leave the export folder`() {
        listOf("../x", "a/b", "..", "", "a\\b").forEach { name -> assertRefused { BAKERY.copy(name = name) } }
    }

    @Test
    fun `refuses corrections at the wrong level`() {
        assertRefused { book().copy(edits = edits) }
        assertRefused { BAKERY.copy(parts = listOf(ExportPart(1, listOf(BAKERY_IMAGE), edits = edits))) }
        assertRefused { BAKERY.copy(labelModifiedAt = ADDED_AT) }
    }

    @Test
    fun `refuses corrections without a date`() {
        assertRefused { edits.copy(modifiedAt = null) }
        assertRefused { ExportEdits(freeFields = listOf(ExportFreeField("Hall", "4"))) }
        assertRefused { ExportEdits(fields = mapOf(ExportField.EMAILS to emptyList())) }
    }

    private fun assertRefused(create: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java) { create() }
    }
}
