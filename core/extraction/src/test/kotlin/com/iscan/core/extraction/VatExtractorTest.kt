package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Test

class VatExtractorTest {
    private val extractor = VatExtractor()

    @Test
    fun `reads French numbers with a valid key`() {
        assertEquals(listOf("FR 44 732 829 320"), extractor.raw("TVA intracom. : FR 44 732 829 320"))
        assertEquals(listOf("FR83404833048"), extractor.normalized("FR83 404833048"))
    }

    @Test
    fun `reads foreign numbers only after a label`() {
        assertEquals(listOf("BE0123456789"), extractor.normalized("TVA BE 0123.456.789"))
        assertEquals(listOf("DE123456789"), extractor.normalized("USt-IdNr. DE123456789 Berlin"))
        extractor.assertNothingIn("DE 123456789", "Réf. SE 123456789012")
    }

    @Test
    fun `ignores wrong keys and damaged numbers`() =
        extractor.assertNothingIn(
            "FR 45 732 829 320",
            "FR 4O 732 829 320",
            "FR 44 732 829 32",
            "44 732 829 320",
            "FR76 3000 6000 0112 3456 7890 189",
        )
}
