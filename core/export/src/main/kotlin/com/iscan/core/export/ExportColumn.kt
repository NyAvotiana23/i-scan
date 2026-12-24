package com.iscan.core.export

/** A choice in the list of CSV columns. [header] is unique among the columns of an export. */
sealed interface ExportColumn {
    val header: String
}

/** Built-in fields, in export order. [header] is also the JSON key. */
enum class ExportField(
    override val header: String,
    internal val label: String,
) : ExportColumn {
    EMAILS("emails", "E-mails"),
    PHONES("telephones", "Téléphones"),
    SITES("sites", "Sites web"),
    SIRET("siret", "SIRET"),
    SIREN("siren", "SIREN"),
    VAT("tva", "TVA intracommunautaire"),
    ADDRESSES("adresses", "Adresses"),
    SOCIAL_NETWORKS("reseaux_sociaux", "Réseaux sociaux"),
}

enum class StandardColumn(
    override val header: String,
    internal val read: (ExportScope) -> String,
) : ExportColumn {
    DOCUMENT_ID("document_id", { it.document.id }),
    CATEGORY("categorie", { it.document.category.name }),
    NUMBER("numero", { it.document.number.toString() }),
    ADDED_ON("date_ajout", {
        it.document.addedAt
            .toLocalDate()
            .toString()
    }),
    SOURCE("source", { it.document.source.name }),
    LABEL("libelle", { it.document.label }),
    COMPANY("entreprise", { scope -> scope.companies().joinValues() }),
    PART("partie", { scope -> scope.parts.map { scope.document.partKey(it) }.joinValues() }),
    CODES("codes_qr", { scope -> scope.codes().joinValues() }),
    FREE_FIELDS("champs_libres", { scope ->
        scope.edits.freeFields
            .map { "${it.name}=${it.value}" }
            .joinValues()
    }),
    PAGE_TEXT("texte_page", { it.pageText() }),
    CORRECTED("corrige_manuellement", { if (it.isCorrected()) "oui" else "non" }),
    OCR_STATUS("statut_ocr", { it.ocrStatus().name }),
    PATH("chemin", { it.path() }),
}

/** Stands for `texte_face_1` to `texte_face_N`: N is only known when the export starts. */
data object FaceTextColumns : ExportColumn {
    override val header = "texte_face"
}

data class CustomFieldColumn(
    val field: ExportCustomField,
) : ExportColumn {
    override val header =
        if (field.key in RESERVED_HEADERS || field.key.startsWith(FaceTextColumns.header)) {
            "champ_${field.key}"
        } else {
            field.key
        }
}

/**
 * @property key JSON key and CSV header, such as `stand`.
 * @property name name shown in the text export, such as `Stand`.
 */
data class ExportCustomField(
    val key: String,
    val name: String,
)

private val RESERVED_HEADERS = (StandardColumn.entries + ExportField.entries).map { it.header }.toSet()

private val COLUMNS_BEFORE_FIELDS =
    listOf(
        StandardColumn.DOCUMENT_ID,
        StandardColumn.CATEGORY,
        StandardColumn.NUMBER,
        StandardColumn.ADDED_ON,
        StandardColumn.SOURCE,
        StandardColumn.LABEL,
        StandardColumn.COMPANY,
        StandardColumn.PART,
    )

private val COLUMNS_AFTER_FIELDS =
    listOf(
        StandardColumn.FREE_FIELDS,
        FaceTextColumns,
        StandardColumn.PAGE_TEXT,
        StandardColumn.CORRECTED,
        StandardColumn.OCR_STATUS,
        StandardColumn.PATH,
    )

fun defaultColumns(customFields: List<ExportCustomField>): List<ExportColumn> =
    COLUMNS_BEFORE_FIELDS +
        ExportField.entries +
        StandardColumn.CODES +
        customFields.map(::CustomFieldColumn) +
        COLUMNS_AFTER_FIELDS

internal const val VALUE_SEPARATOR = " | "

internal fun List<String>.joinValues() = joinToString(VALUE_SEPARATOR)
