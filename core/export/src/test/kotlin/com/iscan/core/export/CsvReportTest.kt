package com.iscan.core.export

import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportColumn.Provided
import com.iscan.core.model.FieldRef
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.ValueOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvReportTest {
    @Test
    fun `writes the default columns in order`() {
        val expected =
            "\uFEFFdocument_id;categorie;numero;date_ajout;source;libelle;libelles;entreprise;partie;emails;" +
                "telephones;sites;siret;siren;tva;adresses;reseaux_sociaux;codes_qr;stand;champs_libres;" +
                "texte_face_1;texte_face_2;texte_page;corrige_manuellement;statut_ocr;chemin\r\n"
        assertEquals(expected, CsvReport(request(customFields = listOf(STAND)), maxFaces = 2).header())
    }

    @Test
    fun `writes one row per document in faces`() {
        val expected =
            "flyer-001;Flyer;1;2026-12-05;SCAN;boulangerie-martin;Clients | Salons › Lyon;" +
                "Boulangerie Martin (à vérifier);face-1 | face-2;;" +
                "01 23 45 67 89;https://exemple.fr;;;;;;https://exemple.fr;B12;;" +
                "\"Boulangerie Martin\n01 23 45 67 89\";Dos;;non;TERMINE;" +
                "flyers/20261205_flyer-001_boulangerie-martin\r\n"
        val document = BAKERY.copy(parts = BAKERY.parts + ExportPart(2, listOf(image("dos", "Dos"))))
        assertEquals(expected, CsvReport(request(customFields = listOf(STAND)), maxFaces = 2).rows(document))
    }

    @Test
    fun `writes one row per page in pages`() {
        val path = "livres/20261205_livre-001_salon"
        val start = "livre-001;Livre de salon;1;2026-12-05;IMPORT;salon;"
        val expected =
            "$start;Alpha | Beta;page-001;;;;;;;;;;Hall=4;;Page une;oui;TERMINE;$path/page-001\r\n" +
                "$start;;page-002;;;;;;;;;;;;;non;SANS_TEXTE;$path/page-002\r\n"
        assertEquals(expected, CsvReport(request(), maxFaces = 1).rows(book()))
    }

    @Test
    fun `uses corrected values and formats numbers`() {
        val values = listOf("+33 1 23 45 67 89", "+44 20 7946 0958").map { ExportValue(it, ValueOrigin.MANUAL) }
        val corrected = BAKERY_IMAGE.copy(textCorrection = ExportTextCorrection("Corrigé", ADDED_AT))
        val document =
            BAKERY.copy(
                parts = listOf(ExportPart(1, listOf(corrected), fields = BAKERY_FIELDS)),
                edits =
                    ExportEdits(
                        companies = listOf(company("Boulangerie Martine")),
                        fields =
                            mapOf(
                                PHONE to values,
                                WEBSITE to emptyList(),
                                SIRET to listOf(ExportValue("12345678900012", ValueOrigin.MANUAL)),
                            ),
                        modifiedAt = ADDED_AT,
                    ),
            )
        val columns =
            listOf(
                Provided.FACE_TEXTS,
                Provided.COMPANY,
                Provided.PHONES,
                Provided.WEBSITES,
                Provided.SIRET,
                Provided.CORRECTED,
            )
        assertEquals(
            "flyer-001;Corrigé;Boulangerie Martine;01 23 45 67 89 | +44 20 7946 0958;;123 456 789 00012;oui\r\n",
            CsvReport(request().copy(columns = columns), maxFaces = 1).rows(document),
        )
    }

    @Test
    fun `writes a number once when it is spelled in two ways`() {
        val phones = listOf("0123456789", "01 23 45 67 89", "+33123456789")
        val numbers = listOf("123 456 789 00012", "12345678900012")
        val part = ExportPart(1, listOf(BAKERY_IMAGE), fields = mapOf(PHONE to phones, SIRET to numbers))
        val report = CsvReport(request().copy(columns = listOf(Provided.PHONES, Provided.SIRET)), maxFaces = 1)
        assertEquals(
            "flyer-001;01 23 45 67 89;123 456 789 00012\r\n",
            report.rows(BAKERY.copy(parts = listOf(part))),
        )
    }

    @Test
    fun `uses corrected custom fields and marks every page of a book with a typed label`() {
        val stand = mapOf<FieldRef, List<ExportValue>>(STAND_FIELD to listOf(ExportValue("C3", ValueOrigin.MANUAL)))
        val columns = listOf(ExportColumn.Custom(STAND.id), Provided.LABEL, Provided.CORRECTED)
        val report = CsvReport(request(customFields = listOf(STAND)).copy(columns = columns), maxFaces = 1)
        val corrected = BAKERY.copy(edits = ExportEdits(fields = stand, modifiedAt = ADDED_AT))
        assertEquals("flyer-001;C3;boulangerie-martin;oui\r\n", report.rows(corrected))
        assertEquals(
            "livre-001;;habitat;oui\r\n".repeat(2),
            report.rows(book().copy(label = "habitat", labelModifiedAt = ADDED_AT)),
        )
    }

    @Test
    fun `joins the images of a face and keeps the most urgent status`() {
        val images =
            listOf(
                image("a", "Haut"),
                image("b", null, OcrStatus.NO_TEXT).copy(number = 2),
                image("c", "Bas").copy(number = 3),
            )
        val columns = listOf(Provided.FACE_TEXTS, Provided.OCR_STATUS)
        val report = CsvReport(request().copy(columns = columns), maxFaces = 1)

        fun row(more: List<OcrStatus>) =
            report.rows(BAKERY.copy(parts = listOf(ExportPart(1, images + more.map { image("d", null, it) }))))
        assertEquals("flyer-001;\"Haut\nBas\";TERMINE\r\n", row(emptyList()))
        assertEquals("flyer-001;\"Haut\nBas\";EN_ATTENTE\r\n", row(listOf(OcrStatus.PENDING)))
        val all = OcrStatus.entries
        assertEquals("flyer-001;\"Haut\nBas\";EN_COURS\r\n", row(all - OcrStatus.ERROR))
        assertEquals("flyer-001;\"Haut\nBas\";ERREUR\r\n", row(all))
    }

    @Test
    fun `keeps the chosen order and always has the document id`() {
        val clash = STAND.copy(key = "emails", name = "Emails")

        fun header(vararg columns: ExportColumn) =
            CsvReport(request(customFields = listOf(clash)).copy(columns = columns.toList()), maxFaces = 0).header()
        assertEquals("\uFEFFdocument_id;emails;libelle\r\n", header(Provided.EMAILS, Provided.LABEL))
        assertEquals("\uFEFFlibelle;document_id\r\n", header(Provided.LABEL, Provided.DOCUMENT_ID))
        assertEquals("\uFEFFdocument_id;champ_emails\r\n", header(ExportColumn.Custom(clash.id)))
        // Its field was deleted since the columns were chosen.
        assertEquals("\uFEFFdocument_id\r\n", header(ExportColumn.Custom(99)))
    }

    @Test
    fun `escapes quotes, separators and line breaks`() {
        assertEquals("Éric à Orléans", csvCell("Éric à Orléans"))
        assertEquals("\"a;b\"", csvCell("a;b"))
        assertEquals("\"dit \"\"Le Four\"\"\"", csvCell("dit \"Le Four\""))
        assertEquals("\"a\r\nb\nc\"", csvCell("a\r\nb\nc"))
    }

    @Test
    fun `neutralises formulas`() {
        listOf("=1+1", "+33", "+33123456789", "+33 612 345 678", "+33 1+1", "-1", "@SUM(A1)", "\tx", "＝1").forEach {
            assertEquals("'$it", csvCell(it))
        }
        assertEquals("\"'=1+2\"\";=1+2\"", csvCell("=1+2\";=1+2"))
        assertEquals("\"'\r=1\"", csvCell("\r=1"))
        assertEquals("a=1", csvCell("a=1"))
        listOf("+33 1 23 45 67 89", "+44 20 7946 0958 | +33 1 23 45 67 89").forEach { assertEquals(it, csvCell(it)) }
    }

    @Test
    fun `refuses to drop a face missing from the summary`() {
        assertThrows(IllegalStateException::class.java) { CsvReport(request(), maxFaces = 0).rows(BAKERY) }
    }

    @Test
    fun `formats the numbers of any country`() {
        fun phones(
            region: String,
            vararg values: String,
        ): String {
            val part = ExportPart(1, listOf(BAKERY_IMAGE), fields = mapOf(PHONE to values.toList()))
            val request = request().copy(columns = listOf(Provided.PHONES), phoneRegion = region)
            return CsvReport(request, maxFaces = 1).rows(BAKERY.copy(parts = listOf(part))).trim()
        }
        assertEquals("flyer-001;06 12 34 56 78", phones("FR", "06.12.34.56.78"))
        assertEquals("flyer-001;01 23 45 67 89", phones("BE", "+33 (0)1 23 45 67 89"))
        assertEquals("flyer-001;+32 470 12 34 56", phones("BE", "0470123456"))
        assertEquals("flyer-001;+44 20 7946 0958 | 01 23 45 67 89", phones("FR", "+442079460958", "0123456789"))
        assertEquals("flyer-001;3630", phones("FR", "3630"))
    }
}
