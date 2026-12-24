package com.iscan.core.extraction

import com.iscan.core.model.FieldType
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private val phones = LibPhoneNumbers()
    private val checker = FormatChecker(phones)
    private val formatter = ValueFormatter(phones)

    @Test
    fun `accepts correct values`() {
        val values =
            mapOf(
                FieldType.EMAIL to " Contact@exemple.fr ",
                FieldType.PHONE to "01 23 45 67 89",
                FieldType.WEBSITE to "exemple.fr",
                FieldType.SIRET to "732 829 320 00074",
                FieldType.SIREN to "732829320",
                FieldType.VAT to "FR 44 732 829 320",
                FieldType.ADDRESS to "Paris",
                FieldType.SOCIAL to "@martin",
            )
        values.forEach { (field, value) -> assertEquals(value, false, checker.isDoubtful(field, value)) }
    }

    @Test
    fun `warns about doubtful values`() {
        val values =
            listOf(
                FieldType.EMAIL to "contact@exemple",
                FieldType.PHONE to "01 23 45 67",
                FieldType.PHONE to "01 23 45 67 89 le matin",
                FieldType.WEBSITE to "exemple",
                FieldType.SIRET to "732 829 320 00075",
                FieldType.SIRET to "732 829 320 0OO74",
                FieldType.SIREN to "73282932",
                FieldType.SIREN to "",
                FieldType.VAT to "FR 45 732 829 320",
                FieldType.VAT to "44732829320",
            )
        values.forEach { (field, value) -> assertEquals("$field $value", true, checker.isDoubtful(field, value)) }
    }

    @Test
    fun `formats values for a spreadsheet`() {
        assertEquals("01 23 45 67 89", formatter.format(FieldType.PHONE, "+33123456789"))
        assertEquals("01 23 45 67 89", formatter.format(FieldType.PHONE, "01.23.45.67.89"))
        assertEquals("+32 2 555 01 23", formatter.format(FieldType.PHONE, "+3225550123"))
        assertEquals("732 829 320 00074", formatter.format(FieldType.SIRET, "73282932000074"))
        assertEquals("732 829 320", formatter.format(FieldType.SIREN, "732.829.320"))
    }

    @Test
    fun `leaves values without the expected form unchanged`() {
        assertEquals("poste 12", formatter.format(FieldType.PHONE, "poste 12"))
        assertEquals("7328O", formatter.format(FieldType.SIRET, "7328O"))
        assertEquals("a@exemple.fr", formatter.format(FieldType.EMAIL, "a@exemple.fr"))
    }
}
