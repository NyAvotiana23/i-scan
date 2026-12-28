package com.iscan.core.export

import com.iscan.core.model.CategorySettings
import com.iscan.core.model.CustomField
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.model.Organization
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal const val METADATA_FILE = "meta-data-ocr.json"
private const val SCHEMA_VERSION = 1
private val prettyJson = Json { prettyPrint = true }

/** `meta-data-ocr.json`: original values, then the corrections apart. */
internal class MetadataReport(
    private val customFields: List<CustomField>,
) {
    fun of(
        row: ExportRow,
        part: ExportPart,
        image: ExportImage,
    ): String {
        val document = row.document
        val json =
            buildJsonObject {
                put("schema_version", SCHEMA_VERSION)
                put("document_id", document.id)
                putJsonObject("categorie") { putIdentity(document.category) }
                put("numero", document.number)
                put("libelle", document.label)
                put("libelles", strings(document.tags))
                put("partie", document.partKey(part))
                put("partie_nom", part.name)
                put("image", image.number)
                put("fichier", image.fileName)
                put("source", image.source.name)
                put("ajoute_le", document.addedAt.toIso())
                put("fichier_origine", image.originalFileName)
                put("date_origine", image.originalDate?.toIso())
                put("largeur_px", image.widthPx)
                put("hauteur_px", image.heightPx)
                put("ocr", ocr(image.ocr))
                put("codes", codes(image.codes))
                putJsonObject("champs") {
                    FieldType.entries.forEach { put(it.header, strings(part.fields[FieldRef.BuiltIn(it)].orEmpty())) }
                }
                putJsonObject("champs_personnalises") {
                    customFields.forEach { put(it.key, strings(part.fields[FieldRef.Custom(it.id)].orEmpty())) }
                }
                put("entreprise", companies(row.edits.companies))
                put("corrections", corrections(row, image))
            }
        return prettyJson.encodeToString(JsonObject.serializer(), json)
    }

    /** A null field was not corrected; an empty list means that the user removed its values. */
    private fun corrections(
        row: ExportRow,
        image: ExportImage,
    ): JsonElement {
        val modifiedAt = row.modifiedAt(image) ?: return JsonNull
        return buildJsonObject {
            put("libelle", row.document.run { label.takeIf { labelModifiedAt != null } })
            put("texte", image.textCorrection?.text)
            putJsonObject("champs") {
                FieldType.entries.forEach { put(it.header, corrected(row.edits.fields[FieldRef.BuiltIn(it)])) }
            }
            putJsonObject("champs_personnalises") {
                customFields.forEach { put(it.key, corrected(row.edits.fields[FieldRef.Custom(it.id)])) }
            }
            putJsonArray("champs_libres") {
                row.edits.freeFields.forEach { field ->
                    addJsonObject {
                        put("nom", field.name)
                        put("valeur", field.value)
                    }
                }
            }
            put("modifie_le", modifiedAt.toIso())
        }
    }
}

/** Everything in `index.json` but the documents, which are written one by one. */
internal fun indexHeader(
    request: ExportRequest,
    categories: Collection<CategorySettings>,
): JsonObject =
    buildJsonObject {
        put("schema_version", SCHEMA_VERSION)
        put("exporte_le", request.exportedAt.toIso())
        putJsonObject("filtres") {
            put("portee", request.filters.scope)
            put("categories", strings(request.filters.categories))
            put("du", request.filters.from?.toString())
            put("au", request.filters.to?.toString())
        }
        putJsonArray("categories") {
            categories.forEach { category ->
                addJsonObject {
                    putIdentity(category)
                    put("dossier", category.folder)
                    put("nombre_max_faces", category.maxFaces.takeIf { category.organization == Organization.FACES })
                }
            }
        }
    }

internal fun indexEntry(
    document: ExportDocument,
    withImages: Boolean,
): JsonObject =
    buildJsonObject {
        put("document_id", document.id)
        put("categorie", document.category.prefix)
        put("numero", document.number)
        put("libelle", document.label)
        put("libelles", strings(document.tags))
        put("ajoute_le", document.addedAt.toIso())
        put("chemin", document.path)
        putJsonArray("images") {
            document.parts.forEach { part ->
                part.images.forEach { image ->
                    val folder = document.imagePath(part, image)
                    addJsonObject {
                        put("partie", document.partKey(part))
                        put("image", image.number)
                        put("fichier", if (withImages) "$folder/${image.fileName}" else null)
                        put("metadonnees", "$folder/$METADATA_FILE")
                    }
                }
            }
        }
    }

private fun JsonObjectBuilder.putIdentity(category: CategorySettings) {
    put("nom", category.name)
    put("prefixe", category.prefix)
    put("organisation", category.organization.name)
}

private fun ocr(ocr: ExportOcr) =
    buildJsonObject {
        put("statut", ocr.status.exportName)
        put("moteur", ocr.engine)
        put("traite_le", ocr.processedAt?.toIso())
        put("premiere_ligne", ocr.firstLine)
        put("texte", ocr.text)
        putJsonArray("blocs") {
            ocr.blocks.forEach { block ->
                addJsonObject {
                    put("texte", block.text)
                    put("confiance", number(block.confidence))
                    putJsonObject("position") {
                        put("x", number(block.x))
                        put("y", number(block.y))
                        put("largeur", number(block.width))
                        put("hauteur", number(block.height))
                    }
                }
            }
        }
    }

/** NaN and infinity do not exist in JSON. */
private fun number(value: Float?): JsonPrimitive = JsonPrimitive(value?.takeIf { it.isFinite() })

private fun codes(codes: List<DetectedCode>) =
    buildJsonArray {
        codes.forEach { code ->
            addJsonObject {
                put("format", code.format)
                put("contenu", code.content)
            }
        }
    }

private fun companies(companies: List<ExportCompany>) =
    buildJsonArray {
        companies.forEach { company ->
            addJsonObject {
                put("valeur", company.value)
                put("origine", company.origin.exportName)
                put("a_verifier", company.toVerify)
            }
        }
    }

private fun corrected(values: List<ExportValue>?): JsonElement =
    if (values == null) {
        JsonNull
    } else {
        buildJsonArray {
            values.forEach { value ->
                addJsonObject {
                    put("valeur", value.value)
                    put("origine", value.origin.exportName)
                }
            }
        }
    }

private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))

private fun OffsetDateTime.toIso(): String =
    truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
