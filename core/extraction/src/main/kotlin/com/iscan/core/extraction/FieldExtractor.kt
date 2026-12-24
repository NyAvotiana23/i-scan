package com.iscan.core.extraction

/** Built-in fields. The caller stores and exports them; this module only fills them. */
enum class FieldType { EMAIL, PHONE, WEBSITE, SIRET, SIREN, VAT, ADDRESS, SOCIAL }

/** Text (or code content) to read. [id] is chosen by the caller and copied into every result. */
data class SourceText(
    val id: String,
    val text: String,
)

/**
 * One value found in a source.
 *
 * @property raw the value exactly as read, for display and JSON.
 * @property normalized canonical form, to compare two spellings of the same value.
 */
data class ExtractedValue(
    val field: FieldType,
    val raw: String,
    val normalized: String,
    val sourceId: String,
)

/** Finds the values of one field. When in doubt, an extractor returns nothing. */
interface FieldExtractor {
    val field: FieldType

    /** Values in reading order, without duplicates inside [source]. */
    fun extract(source: SourceText): List<ExtractedValue>
}

/** Same value on several parts: keeps the first one. For views that merge a whole document. */
fun List<ExtractedValue>.distinctValues(): List<ExtractedValue> = distinctBy { it.field to it.normalized }

internal data class Match(
    val raw: String,
    val normalized: String,
)

internal fun List<Match>.toValues(
    field: FieldType,
    source: SourceText,
): List<ExtractedValue> = map { ExtractedValue(field, it.raw, it.normalized, source.id) }.distinctValues()
