package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneExtractorTest {
    private val extractor = PhoneExtractor(LibPhoneNumbers())

    @Test
    fun `reads the usual French spellings`() {
        val spellings =
            listOf(
                "01 23 45 67 89",
                "01.23.45.67.89",
                "01-23-45-67-89",
                "0123456789",
                "+33 1 23 45 67 89",
                "+33 (0)1 23 45 67 89",
                "01·23·45·67·89",
                "01 • 23 • 45 • 67 • 89",
            )
        spellings.forEach { assertEquals(it, listOf("+33123456789"), extractor.normalized("Tél. : $it")) }
        assertEquals(listOf("01.23.45.67.89"), extractor.raw("Tél. 01.23.45.67.89"))
        assertEquals(listOf("01 • 23 • 45 • 67 • 89"), extractor.raw("Tél. 01 • 23 • 45 • 67 • 89"))
    }

    @Test
    fun `reads several numbers of a line and of consecutive lines`() {
        val expected = listOf("+33123456789", "+33612345678")
        assertEquals(expected, extractor.normalized("01 23 45 67 89 / 06 12 34 56 78"))
        assertEquals(expected, extractor.normalized("01 23 45 67 89/06 12 34 56 78"))
        assertEquals(expected, extractor.normalized("01.23.45.67.89/06.12.34.56.78"))
        assertEquals(expected, extractor.normalized("0123456789/+33612345678"))
        assertEquals(expected, extractor.normalized("01 23 45 67 89 - 06 12 34 56 78"))
        assertEquals(expected, extractor.normalized("T 01 23 45 67 89\n06 12 34 56 78"))
    }

    @Test
    fun `reads foreign and toll-free numbers`() {
        assertEquals(listOf("+3225550123"), extractor.normalized("Bruxelles +32 2 555 01 23"))
        assertEquals(listOf("+33800123456"), extractor.normalized("N° vert 0 800 123 456"))
    }

    @Test
    fun `uses the default region`() {
        assertEquals(listOf("+3225550123"), PhoneExtractor(LibPhoneNumbers("BE")).normalized("02 555 01 23"))
        extractor.assertNothingIn("Tel 02 555 01 23")
    }

    @Test
    fun `never reads a company number as a phone number`() {
        val texts =
            arrayOf(
                "SIRET 732 829 320 00074",
                "SIREN 732 829 320",
                "RCS Paris 732829320",
                "TVA FR 44 732 829 320",
                "SIRET 012 345 678 90123",
                "IBAN FR76 3000 6000 0112 3456 7890 189",
            )
        extractor.assertNothingIn(*texts)
        PhoneExtractor(LibPhoneNumbers("BE")).assertNothingIn("TVA BE 0225.550.123")
        PhoneExtractor(LibPhoneNumbers("ES")).assertNothingIn("SIREN 732 829 320")
    }

    @Test
    fun `ignores damaged numbers and other digits`() =
        extractor.assertNothingIn(
            "O1 23 45 67 89",
            "01 23 45 67 8",
            "01 23 45 67 890",
            "Du 12 au 15/03/2026 de 10h à 19h",
            "75011 Paris",
            "Prix : 1 250,00 €",
        )
}
