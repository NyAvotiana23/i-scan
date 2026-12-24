package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanyNumbersTest {
    private val siret = SiretExtractor()
    private val siren = SirenExtractor()

    @Test
    fun `reads a SIRET whatever its spaces`() {
        val spellings =
            listOf("73282932000074", "732 829 320 00074", "732.829.320.00074", "732 829 320 000 74", "732829320 00074")
        spellings.forEach {
            assertEquals(it, listOf("73282932000074"), siret.normalized("SIRET : $it - APE 4332A"))
            assertEquals(it, listOf(it), siret.raw("N° Siret $it"))
        }
    }

    @Test
    fun `reads a SIREN`() {
        assertEquals(listOf("732 829 320"), siren.raw("RCS Paris 732 829 320"))
        assertEquals(listOf("732829320"), siren.normalized("RCS (Paris) 732829320."))
    }

    @Test
    fun `a SIRET or a VAT number does not give a SIREN`() =
        siren.assertNothingIn("732 829 320 00074", "73282932000074", "FR44732829320", "FR 44 732 829 320")

    @Test
    fun `a phone number does not give a SIREN`() =
        siren.assertNothingIn(
            "+33 732 829 320",
            "+33 (0)732 829 320",
            "+33 (0) 732 829 320",
            "0732829320",
            "07 32 82 93 20",
            "Tél : 732 829 320",
            "Mobile 732829320",
            "O732829320",
        )

    @Test
    fun `ignores wrong keys and misread digits`() {
        siret.assertNothingIn(
            "732 829 320 00075",
            "732 829 321 00074",
            "732 829 32O OOO74",
            "000 000 000 00000",
            "7328293200007",
        )
        siren.assertNothingIn("732 829 321", "000 000 000", "73282932", "7328293201")
    }

    @Test
    fun `La Poste uses the sum of the digits`() {
        assertTrue(isSiret("35600000000048"))
        assertTrue(isSiret("35600000049639"))
        assertFalse(isSiret("35600000049638"))
        assertEquals(listOf("356 000 000 49639"), siret.raw("SIRET 356 000 000 49639"))
    }
}
