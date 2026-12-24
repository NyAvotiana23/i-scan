package com.iscan.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportColumnStorageTest {
    @Test
    fun `keeps the order and the personal fields`() {
        val columns = listOf(ExportColumn.Custom(12), ExportColumn.Provided.LABEL, ExportColumn.Provided.DOCUMENT_ID)

        assertEquals("CUSTOM:12,LABEL,DOCUMENT_ID", columns.toStorage())
        assertEquals(columns, exportColumnsOf(columns.toStorage()))
    }

    @Test
    fun `leaves out what it does not know`() {
        assertEquals(listOf(ExportColumn.Provided.PATH), exportColumnsOf("FUTURE,CUSTOM:x,,PATH"))
    }
}
