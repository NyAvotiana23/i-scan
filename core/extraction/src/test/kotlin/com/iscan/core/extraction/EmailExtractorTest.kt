package com.iscan.core.extraction

import com.iscan.core.model.FieldType
import org.junit.Assert.assertEquals
import org.junit.Test

class EmailExtractorTest {
    private val extractor = EmailExtractor()

    @Test
    fun `reads addresses in lower case and once`() {
        val text =
            "Email : Contact@Boulangerie-Martin.FR\n" +
                "contact@boulangerie-martin.fr, j.dupont+salon@mail.exemple.com."
        assertEquals(listOf("Contact@Boulangerie-Martin.FR", "j.dupont+salon@mail.exemple.com"), extractor.raw(text))
        assertEquals("contact@boulangerie-martin.fr", extractor.normalized(text).first())
    }

    @Test
    fun `accepts the endings used by event companies`() {
        val addresses = listOf("a@exemple.catering", "b@exemple.management", "c@exemple.tours")
        assertEquals(addresses, extractor.raw(addresses.joinToString("\n")))
    }

    @Test
    fun `keeps the source`() {
        val value = extractor.extract(SourceText("face-2", "a.martin@exemple.fr")).single()
        assertEquals(ExtractedValue(FieldType.EMAIL, "a.martin@exemple.fr", "a.martin@exemple.fr", "face-2"), value)
    }

    @Test
    fun `ignores addresses damaged by OCR`() =
        extractor.assertNothingIn(
            "contact @ exemple.fr",
            "contact@exemple",
            "contact@exemple.corn",
            "contact@exemple,fr",
            "éric@exemple.fr",
            "contact@évasion.fr",
            "contact@@exemple.fr",
            "a..b@exemple.fr",
            "@boulangerie.martin",
        )
}
