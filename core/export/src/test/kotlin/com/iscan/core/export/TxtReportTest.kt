package com.iscan.core.export

import com.iscan.core.model.OcrStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class TxtReportTest {
    @Test
    fun `follows the example of the specification`() {
        val front = image("recto", "Boulangerie Martin\n01 23 45 67 89")
        val document =
            BAKERY.copy(
                parts =
                    listOf(
                        ExportPart(
                            1,
                            listOf(front),
                            fields = mapOf(PHONE to listOf("01 23 45 67 89")),
                        ),
                        ExportPart(2, listOf(image("verso", null, OcrStatus.NO_TEXT))),
                    ),
            )
        val expected =
            """
            === flyer-001 | 20261205 | boulangerie-martin ===
            [FACE 1]
            Boulangerie Martin
            01 23 45 67 89

            [FACE 2]
            (aucun texte)

            [CHAMPS]
            Entreprise : Boulangerie Martin (à vérifier)
            Téléphones : 01 23 45 67 89


            """.trimIndent()
        assertEquals(expected, TxtReport(emptyList()).section(document))
    }

    @Test
    fun `uses corrected values and lists the fields of each page`() {
        val book = book()
        val second = book.parts[1].images.single()
        val corrected = second.copy(textCorrection = ExportTextCorrection("Relu", ADDED_AT))
        val expected =
            """
            === livre-001 | 20261205 | salon ===
            [PAGE 1]
            Page une

            [CHAMPS PAGE 1]
            Entreprise : Alpha | Beta
            Hall : 4

            [PAGE 2]
            Relu


            """.trimIndent()
        val document = book.copy(parts = listOf(book.parts[0], ExportPart(2, listOf(corrected))))
        assertEquals(expected, TxtReport(listOf(STAND)).section(document))
    }
}
