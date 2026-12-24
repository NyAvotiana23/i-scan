package com.iscan.core.extraction

import com.iscan.core.model.FieldType
import com.iscan.core.model.FieldType.ADDRESS
import com.iscan.core.model.FieldType.EMAIL
import com.iscan.core.model.FieldType.PHONE
import com.iscan.core.model.FieldType.SIRET
import com.iscan.core.model.FieldType.SOCIAL
import com.iscan.core.model.FieldType.VAT
import com.iscan.core.model.FieldType.WEBSITE
import org.junit.Assert.assertEquals
import org.junit.Test

class FieldExtractionTest {
    private val extraction = FieldExtraction(LibPhoneNumbers())

    private fun text(text: String) = extraction.fromText(SourceText("face-1", text)).map { it.field to it.raw }

    private fun code(content: String) = extraction.fromCode(SourceText("face-1", content)).map { it.field to it.raw }

    @Test
    fun `reads a whole business card`() {
        val card =
            """
            MENUISERIE DUPONT
            Jean Dupont - Gérant
            12 bis, rue de l'Église 35000 RENNES
            Tél. 02 99 00 11 22 - Port. 06 12 34 56 78
            contact@menuiserie-dupont.fr
            www.menuiserie-dupont.fr
            Siret 732 829 320 00074 - TVA FR44732829320
            Instagram : @menuiserie_dupont
            """.trimIndent()
        val expected =
            listOf(
                EMAIL to "contact@menuiserie-dupont.fr",
                PHONE to "02 99 00 11 22",
                PHONE to "06 12 34 56 78",
                WEBSITE to "www.menuiserie-dupont.fr",
                SIRET to "732 829 320 00074",
                VAT to "FR44732829320",
                ADDRESS to "35000 RENNES",
                SOCIAL to "Instagram : @menuiserie_dupont",
            )
        assertEquals(expected, text(card))
    }

    @Test
    fun `a flyer without contact details gives nothing`() =
        assertEquals(
            emptyList<Any>(),
            text(
                "GRAND SALON DE L'HABITAT\nDu 12 au 15 mars 2026\n" +
                    "250 exposants, 12000 visiteurs\n-20% jusqu'au 30.04.26",
            ),
        )

    @Test
    fun `the same value on two faces keeps both sources, or the first one once merged`() {
        val values = listOf("face-1", "face-2").flatMap { extraction.fromText(SourceText(it, "a@exemple.fr")) }
        assertEquals(listOf("face-1", "face-2"), values.map { it.sourceId })
        assertEquals(listOf("face-1"), values.distinctValues().map { it.sourceId })
    }

    @Test
    fun `reads simple codes`() {
        assertEquals(listOf(WEBSITE to "https://exemple.menu/Carte_(midi)"), code("https://exemple.menu/Carte_(midi)"))
        assertEquals(listOf(WEBSITE to "HTTPS://EXEMPLE.FR"), code("HTTPS://EXEMPLE.FR"))
        assertEquals(
            listOf(SOCIAL to "https://www.instagram.com/martin?igsh=1"),
            code("https://www.instagram.com/martin?igsh=1"),
        )
        assertEquals(listOf(EMAIL to "contact@exemple.fr"), code("mailto:contact%40exemple.fr?subject=Bonjour"))
        assertEquals(listOf(PHONE to "+33123456789"), code("tel:+33123456789"))
    }

    @Test
    fun `ignores other codes`() {
        listOf(
            "",
            "3760123456789",
            "WIFI:S:Salon;T:WPA;P:0123456789;;",
            "mailto:",
            "tel:",
            "tel:%",
            "BEGIN:VCARD",
            "https://",
        ).forEach { assertEquals(it, emptyList<Any>(), code(it)) }
    }

    @Test
    fun `reads a vCard 3`() {
        val card =
            "BEGIN:VCARD\r\nVERSION:3.0\r\nN:Dupont;Jean\r\nORG:Menuiserie Dupont\r\n" +
                "item1.EMAIL;TYPE=INTERNET:jean@menuiserie-\r\n dupont.fr\r\nTEL;TYPE=CELL:06 12 34 56 78\r\n" +
                "TEL;VALUE=uri:tel:+33-2-99-00-11-22\r\nURL:https\\://menuiserie-dupont.fr\r\n" +
                "ADR;TYPE=WORK:;;12 rue de l'Église;rennes;;35000;France\r\nEND:VCARD"
        val expected =
            listOf(
                EMAIL to "jean@menuiserie-dupont.fr",
                PHONE to "06 12 34 56 78",
                PHONE to "+33-2-99-00-11-22",
                WEBSITE to "https://menuiserie-dupont.fr",
                ADDRESS to "35000 Rennes",
            )
        assertEquals(expected, code(card))
    }

    @Test
    fun `reads a vCard 2 with encoded accents and ignores foreign addresses`() {
        fun card(address: String) =
            "BEGIN:VCARD\nVERSION:2.1\nADR;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:$address\nEND:VCARD"
        assertEquals(listOf(ADDRESS to "42000 Saint-Étienne"), code(card(";;1 rue=\n X;Saint-=C3=89tienne;;42000;")))
        assertEquals(emptyList<Any>(), code(card(";;1 Weg;Berlin;;10115;Allemagne")))
    }
}
