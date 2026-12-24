package com.iscan.core.export

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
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
        val pending = ExportOcr(ExportOcrStatus.EN_ATTENTE)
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
                                ExportField.EMAILS to listOf(ExportValue("a@b.fr", ExportOrigin.MANUEL)),
                                ExportField.SITES to emptyList(),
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
            """{"texte":"Corrigé","champs":{"emails":[{"valeur":"a@b.fr","origine":"MANUEL"}],"telephones":null,""" +
                """"sites":[],"siret":null,"siren":null,"tva":null,"adresses":null,"reseaux_sociaux":null},""" +
                """"champs_personnalises":{"stand":null},"champs_libres":[{"nom":"Hall","valeur":"4"}],""" +
                """"modifie_le":"2026-12-05T15:32:10+01:00"}""",
            json["corrections"].toString(),
        )
    }

    private fun documentWith(image: ExportImage) = BAKERY.copy(parts = listOf(ExportPart(1, listOf(image), "Recto")))

    private fun metadata(document: ExportDocument): JsonObject {
        val scope = document.scopes().first()
        val part = scope.parts.first()
        val text = MetadataReport(listOf(STAND)).of(scope, part, part.images.first())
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
