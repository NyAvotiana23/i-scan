package com.iscan.core.export

import com.iscan.core.model.DocumentSource
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.ValueOrigin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class JsonReportTest {
    @Test
    fun `matches the example of the specification`() {
        val expected = checkNotNull(javaClass.getResource("/meta-data-ocr.json")).readText()
        val actual = metadata(BAKERY)
        assertEquals(normalise(Json.parseToJsonElement(expected)), normalise(actual))
        assertEquals(
            Json
                .parseToJsonElement(expected)
                .jsonObject.keys
                .toList(),
            actual.keys.toList(),
        )
    }

    @Test
    fun `writes missing values as null and missing lists as empty`() {
        val pending = ExportOcr(OcrStatus.PENDING)
        val waiting = metadata(documentWith(image("a", null).copy(ocr = pending)))["ocr"]
        assertEquals(
            """{"statut":"EN_ATTENTE","moteur":null,"traite_le":null,"premiere_ligne":null,"texte":null,"blocs":[]}""",
            waiting.toString(),
        )
        listOf(null, Float.NaN).forEach { confidence ->
            val block = ExportBlock("x", confidence, 0f, 0f, 1f, 1f)
            val ocr = pending.copy(blocks = listOf(block))
            val blocks = metadata(documentWith(image("a", null).copy(ocr = ocr))).getValue("ocr").jsonObject["blocs"]
            assertEquals(
                JsonNull,
                blocks
                    ?.jsonArray
                    ?.single()
                    ?.jsonObject
                    ?.get("confiance"),
            )
        }
    }

    @Test
    fun `keeps the original values next to the corrections`() {
        val later = ADDED_AT.plusHours(1)
        val document =
            documentWith(BAKERY_IMAGE.copy(textCorrection = ExportTextCorrection("Corrigé", ADDED_AT))).copy(
                edits =
                    ExportEdits(
                        companies = listOf(company("Boulangerie Martine")),
                        fields =
                            mapOf(
                                EMAIL to listOf(ExportValue("a@b.fr", ValueOrigin.MANUAL)),
                                WEBSITE to emptyList(),
                            ),
                        freeFields = listOf(ExportFreeField("Hall", "4")),
                        modifiedAt = later,
                    ),
            )
        val json = metadata(document)
        val original = metadata(BAKERY)
        listOf("ocr", "champs", "champs_personnalises").forEach { assertEquals(original[it], json[it]) }
        assertEquals(
            """[{"valeur":"Boulangerie Martine","origine":"MANUEL","a_verifier":false}]""",
            json["entreprise"].toString(),
        )
        assertEquals(
            """{"libelle":null,"texte":"Corrigé",""" +
                """"champs":{"emails":[{"valeur":"a@b.fr","origine":"MANUEL"}],"telephones":null,""" +
                """"sites":[],"siret":null,"siren":null,"tva":null,"adresses":null,"reseaux_sociaux":null},""" +
                """"champs_personnalises":{"stand":null},"champs_libres":[{"nom":"Hall","valeur":"4"}],""" +
                """"modifie_le":"2026-12-05T15:32:10+01:00"}""",
            json["corrections"].toString(),
        )
    }

    @Test
    fun `writes corrected custom fields`() {
        val stand = listOf(ExportValue("C3", ValueOrigin.MANUAL))
        val edits = ExportEdits(fields = mapOf(STAND_FIELD to stand), modifiedAt = ADDED_AT)
        val json = metadata(BAKERY.copy(edits = edits))
        assertEquals("""{"stand":["B12"]}""", json["champs_personnalises"].toString())
        assertEquals(
            """{"stand":[{"valeur":"C3","origine":"MANUEL"}]}""",
            json.getValue("corrections").jsonObject["champs_personnalises"].toString(),
        )
    }

    @Test
    fun `describes a page and its corrected label`() {
        val first = metadata(book())
        assertEquals("page-001", first.text("partie"))
        val category = """{"nom":"Livre de salon","prefixe":"livre","organisation":"PAGES"}"""
        assertEquals(category, first["categorie"].toString())
        assertEquals(
            listOf("Alpha", "Beta"),
            first.getValue("entreprise").jsonArray.map { it.jsonObject.text("valeur") },
        )
        assertEquals(JsonNull, first.getValue("corrections").jsonObject["libelle"])
        assertEquals(JsonNull, metadata(book(), partIndex = 1)["corrections"])

        val second = metadata(book().copy(label = "habitat", labelModifiedAt = ADDED_AT), partIndex = 1)
        assertEquals("page-002", second.text("partie"))
        assertEquals("[]", second["entreprise"].toString())
        assertEquals("habitat", second.getValue("corrections").jsonObject.text("libelle"))
        assertEquals("2026-12-05T14:32:10+01:00", second.getValue("corrections").jsonObject.text("modifie_le"))
    }

    @Test
    fun `describes the second face and the origin of an imported file`() {
        val imported =
            image("verso", "Dos").copy(
                source = DocumentSource.IMPORT,
                originalFileName = "scan 2.png",
                originalDate = ADDED_AT.minusDays(1),
            )
        val document = BAKERY.copy(parts = BAKERY.parts + ExportPart(2, listOf(imported), "Verso"))
        val json = metadata(document, partIndex = 1)
        assertEquals("face-2", json.text("partie"))
        assertEquals("Verso", json.text("partie_nom"))
        assertEquals("verso.jpg", json.text("fichier"))
        assertEquals("IMPORT", json.text("source"))
        assertEquals("scan 2.png", json.text("fichier_origine"))
        assertEquals("2026-12-04T14:32:10+01:00", json.text("date_origine"))
        // The company belongs to the whole document.
        assertEquals(
            "Boulangerie Martin",
            json
                .getValue("entreprise")
                .jsonArray
                .single()
                .jsonObject
                .text("valeur"),
        )
        assertEquals("SCAN", metadata(document).text("source"))
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun documentWith(image: ExportImage) =
        BAKERY.copy(parts = listOf(ExportPart(1, listOf(image), "Recto", BAKERY_FIELDS)))

    private fun metadata(
        document: ExportDocument,
        partIndex: Int = 0,
    ): JsonObject {
        val part = document.parts[partIndex]
        val row = document.rows().first { part in it.parts }
        val text = MetadataReport(listOf(STAND)).of(row, part, part.images.first())
        return Json.parseToJsonElement(text).jsonObject
    }

    /** 0.10 and 0.1 are the same number. */
    private fun normalise(json: JsonElement): JsonElement =
        when (json) {
            is JsonObject -> JsonObject(json.mapValues { normalise(it.value) })
            is JsonArray -> JsonArray(json.map(::normalise))
            is JsonPrimitive -> if (json.isString) json else json.doubleOrNull?.let(::JsonPrimitive) ?: json
        }
}
