package com.iscan.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportTest {
    @Test
    fun putsPersonalFieldsAfterTheCodes() {
        val columns = ExportColumn.defaults(listOf(7, 8))
        val codes = columns.indexOf(ExportColumn.Provided.CODES)

        assertEquals(ExportColumn.Provided.DOCUMENT_ID, columns.first())
        assertEquals(listOf(ExportColumn.Custom(7), ExportColumn.Custom(8)), columns.subList(codes + 1, codes + 3))
        assertEquals(ExportColumn.Provided.FREE_FIELDS, columns[codes + 3])
        assertEquals(ExportColumn.Provided.entries.size + 2, columns.size)
    }

    @Test
    fun usesThePromptOfACategoryOnlyWhenItIsAlone() {
        val defaults = PromptDefaults(generalId = 1, byCategory = mapOf(10L to 2L))

        assertEquals(2L, defaults.promptFor(setOf(10)))
        assertEquals(1L, defaults.promptFor(setOf(10, 11)))
        assertEquals(1L, defaults.promptFor(setOf(11)))
        assertEquals(1L, defaults.promptFor(emptySet()))
    }

    @Test
    fun neverTurnsAPresetWithoutCategoryIntoACompleteExport() {
        val options = PresetOptions(emptySet(), ExportContent.CSV, null, null, null)

        assertEquals(ExportScope.Categories(emptySet()), options.scope)
        assertEquals(ExportScope.All, options.copy(categoryIds = null).scope)
    }
}
