package com.iscan.core.export

import com.iscan.core.model.CustomField
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportContent
import com.iscan.core.model.FieldType
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.ValueOrigin

// The French words of the exported files. They are a format read by other tools, not texts of the interface.

internal const val VALUE_SEPARATOR = " | "

internal fun List<String>.joinValues() = joinToString(VALUE_SEPARATOR)

internal val ExportContent.isZip: Boolean
    get() = this == ExportContent.FULL_ZIP || this == ExportContent.ZIP_WITHOUT_IMAGES

internal val ExportContent.extension: String
    get() =
        when (this) {
            ExportContent.FULL_ZIP, ExportContent.ZIP_WITHOUT_IMAGES -> "zip"
            ExportContent.CSV -> "csv"
            ExportContent.TXT -> "txt"
        }

internal val OcrStatus.exportName: String
    get() =
        when (this) {
            OcrStatus.PENDING -> "EN_ATTENTE"
            OcrStatus.RUNNING -> "EN_COURS"
            OcrStatus.DONE -> "TERMINE"
            OcrStatus.NO_TEXT -> "SANS_TEXTE"
            OcrStatus.ERROR -> "ERREUR"
        }

internal val ValueOrigin.exportName: String
    get() =
        when (this) {
            ValueOrigin.OCR -> "OCR"
            ValueOrigin.RULE -> "REGLE"
            ValueOrigin.MANUAL -> "MANUEL"
        }

/** JSON key and CSV header. */
internal val FieldType.header: String
    get() =
        when (this) {
            FieldType.EMAIL -> "emails"
            FieldType.PHONE -> "telephones"
            FieldType.WEBSITE -> "sites"
            FieldType.SIRET -> "siret"
            FieldType.SIREN -> "siren"
            FieldType.VAT -> "tva"
            FieldType.ADDRESS -> "adresses"
            FieldType.SOCIAL -> "reseaux_sociaux"
        }

/** Name in the text export. */
internal val FieldType.label: String
    get() =
        when (this) {
            FieldType.EMAIL -> "E-mails"
            FieldType.PHONE -> "Téléphones"
            FieldType.WEBSITE -> "Sites web"
            FieldType.SIRET -> "SIRET"
            FieldType.SIREN -> "SIREN"
            FieldType.VAT -> "TVA intracommunautaire"
            FieldType.ADDRESS -> "Adresses"
            FieldType.SOCIAL -> "Réseaux sociaux"
        }

private val headers =
    mapOf(
        ExportColumn.Provided.DOCUMENT_ID to "document_id",
        ExportColumn.Provided.CATEGORY to "categorie",
        ExportColumn.Provided.NUMBER to "numero",
        ExportColumn.Provided.ADDED_ON to "date_ajout",
        ExportColumn.Provided.SOURCE to "source",
        ExportColumn.Provided.LABEL to "libelle",
        ExportColumn.Provided.TAGS to "libelles",
        ExportColumn.Provided.COMPANY to "entreprise",
        ExportColumn.Provided.PART to "partie",
        ExportColumn.Provided.CODES to "codes_qr",
        ExportColumn.Provided.FREE_FIELDS to "champs_libres",
        ExportColumn.Provided.FACE_TEXTS to "texte_face",
        ExportColumn.Provided.PAGE_TEXT to "texte_page",
        ExportColumn.Provided.CORRECTED to "corrige_manuellement",
        ExportColumn.Provided.OCR_STATUS to "statut_ocr",
        ExportColumn.Provided.PATH to "chemin",
    )

/** The field shown in this column, if it is one found by the rules. */
internal val ExportColumn.Provided.field: FieldType?
    get() =
        when (this) {
            ExportColumn.Provided.EMAILS -> FieldType.EMAIL
            ExportColumn.Provided.PHONES -> FieldType.PHONE
            ExportColumn.Provided.WEBSITES -> FieldType.WEBSITE
            ExportColumn.Provided.SIRET -> FieldType.SIRET
            ExportColumn.Provided.SIREN -> FieldType.SIREN
            ExportColumn.Provided.VAT -> FieldType.VAT
            ExportColumn.Provided.ADDRESSES -> FieldType.ADDRESS
            ExportColumn.Provided.SOCIAL_NETWORKS -> FieldType.SOCIAL
            else -> null
        }

internal val ExportColumn.Provided.header: String
    get() = field?.header ?: headers.getValue(this)

private val reservedHeaders =
    ExportColumn.Provided.entries
        .map { it.header }
        .toSet()

/** A personal field never takes the header of a provided column. */
internal val CustomField.header: String
    get() {
        val isTaken = key in reservedHeaders || key.startsWith(ExportColumn.Provided.FACE_TEXTS.header)
        return if (isTaken) "champ_$key" else key
    }
