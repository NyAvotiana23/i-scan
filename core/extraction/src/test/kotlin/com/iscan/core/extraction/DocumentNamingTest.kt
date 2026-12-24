package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DocumentNamingTest {
    @Test
    fun `finds the first readable line`() {
        assertEquals(
            "Boulangerie Martin",
            DocumentNaming.firstReadableLine(listOf("", "~~ * ~~\n12\nBM\n  Boulangerie Martin \nautre")),
        )
        assertEquals("Été", DocumentNaming.firstReadableLine(listOf("a-b-c-/*\nÉté")))
        assertNull(DocumentNaming.firstReadableLine(listOf("", "01 23 45 67 89\n***")))
        assertNull(DocumentNaming.firstReadableLine(emptyList()))
    }

    @Test
    fun `builds slugs`() {
        val expected =
            mapOf(
                "Boulangerie Martin" to "boulangerie-martin",
                "Salon de l'Habitat" to "salon-de-l-habitat",
                "L’Été à Nîmes" to "l-ete-a-nimes",
                "Cœur & Œuvre — Lætitia Groß" to "coeur-oeuvre-laetitia-gross",
                "Dupont™ ﬁls" to "dupont-fils",
                "İstanbul Kebap" to "istanbul-kebap",
                "Søren Łódź" to "soren-lodz",
                "Кафе Paris" to "paris",
                "Кафе" to "sans-texte",
                "北京" to "sans-texte",
                "***" to "sans-texte",
            )
        expected.forEach { (label, slug) -> assertEquals(slug, DocumentNaming.slug(label)) }
        assertEquals("sans-texte", DocumentNaming.slug(null))
    }

    @Test
    fun `cuts long labels between two words`() {
        val label = "Menuiserie Dupont et fils depuis mille neuf cent"
        assertEquals("menuiserie-dupont-et-fils-depuis-mille", DocumentNaming.slug(label))
        assertEquals("menuiserie-dupont-et", DocumentNaming.slug(label, 20))
        assertEquals("a".repeat(40), DocumentNaming.slug("a".repeat(80)))
        assertEquals("a".repeat(20), DocumentNaming.slug("a".repeat(80), 5))
        assertEquals("a".repeat(60), DocumentNaming.slug("a".repeat(80), 100))
        (20..60).forEach { length ->
            val slug =
                DocumentNaming.slug(
                    "Le Grand Salon de l'Habitat et de la Décoration de Clermont-Ferrand",
                    length,
                )
            assertTrue(slug, slug.length <= length && !slug.endsWith('-'))
        }
    }

    @Test
    fun `builds document and image names`() {
        val name = DocumentNaming.documentName(LocalDate.of(2026, 12, 5), "flyer", 1, "boulangerie-martin")
        assertEquals("20261205_flyer-001_boulangerie-martin", name)
        assertEquals(
            "20261205_flyer-001_boulangerie-martin_face-1_image-1.jpg",
            DocumentNaming.imageFileName(name, DocumentNaming.faceName(1), 1),
        )
        assertEquals("page-012", DocumentNaming.pageName(12))
        assertEquals("livre-1234", DocumentNaming.documentId("livre", 1234))
    }
}
