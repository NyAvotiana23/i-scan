package com.iscan.core.extraction

import org.junit.Assert.assertEquals
import org.junit.Test

class AddressExtractorTest {
    private val extractor = AddressExtractor()

    @Test
    fun `reads the postal code and the town`() {
        val expected =
            mapOf(
                "12 rue de la Paix, 75002 Paris" to "75002 Paris",
                "69100 VILLEURBANNE" to "69100 VILLEURBANNE",
                "F-13100 Aix en Provence" to "13100 Aix en Provence",
                "94120 Fontenay-sous-Bois - France" to "94120 Fontenay-sous-Bois",
                "94240 L'Haÿ-les-Roses" to "94240 L'Haÿ-les-Roses",
                "97400 Saint-Denis Tél : 0262 00 00 00" to "97400 Saint-Denis",
                "13110 Port de Bouc" to "13110 Port de Bouc",
                "42000 St. Étienne" to "42000 St. Étienne",
                "33000 Bordeaux 05 56 00 00 00" to "33000 Bordeaux",
                "20000 Ajaccio ouvert le lundi" to "20000 Ajaccio",
                "RCS 732 829 320 75002 Paris" to "75002 Paris",
                "75002, Paris" to "75002, Paris",
                "75002 - Paris" to "75002 - Paris",
                "35000 RENNES Bretagne" to "35000 RENNES",
                "13100 AIX en PROVENCE" to "13100 AIX en PROVENCE",
                "76600 LE Havre" to "76600 LE Havre",
                "59000 Lille Métropole Nord Expo" to "59000 Lille",
            )
        expected.forEach { (text, address) -> assertEquals(text, listOf(address), extractor.raw(text)) }
    }

    @Test
    fun `keeps Cedex in the original form only`() {
        assertEquals(listOf("75008 Paris Cedex 08"), extractor.raw("75008 Paris Cedex 08 www.exemple.fr"))
        assertEquals(listOf("75008 paris"), extractor.normalized("75008 Paris Cedex 08"))
        assertEquals(listOf("92000 NANTERRE CEDEX"), extractor.raw("92000 NANTERRE CEDEX France"))
    }

    @Test
    fun `the same town in capitals is the same value`() {
        assertEquals(listOf("42000 saint-etienne"), extractor.normalized("42000 Saint-Étienne\n42000 SAINT-ETIENNE"))
        assertEquals(listOf("75002 paris"), extractor.normalized("75002, Paris"))
    }

    @Test
    fun `ignores quantities, foreign codes and other numbers`() =
        extractor.assertNothingIn(
            "12000 visiteurs",
            "12000 VISITEURS",
            "25000 M²",
            "15000 Euros",
            "D-70173 Stuttgart",
            "98000 Monaco",
            "00100 Rome",
            "BP 12345 Paris",
            "75002",
            "75002\nParis",
            "7500 Paris",
            "750O2 Paris",
            "35000 HT",
            "25000 TTC",
            "12000 Emplois",
            "10000 Lumens",
            "Prix 15000 Porsche",
            "Ref 45210 Rouge",
            "Réf. : 45210 Rouge",
        )

    @Test
    fun `does not read the end of a SIRET as a postal code`() {
        val siret = (10_000..10_999).map { "732829320$it" }.first(::isSiret)
        extractor.assertNothingIn("SIRET $siret Paris", "SIRET ${siret.take(9)} ${siret.drop(9)} Paris")
    }
}
