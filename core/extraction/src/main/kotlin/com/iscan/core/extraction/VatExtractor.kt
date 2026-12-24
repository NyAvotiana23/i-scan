package com.iscan.core.extraction

import com.iscan.core.model.FieldType

private const val DIGIT = "(?:[ .\\u00A0\\u202F-]?[0-9])"
private const val VAT_START = "(?<![\\p{L}0-9])"
private const val VAT_END = "(?![\\p{L}0-9]|[ .\\u00A0\\u202F-][0-9])"

/** Structure of the numbers of the other member states (`#` is a digit). */
private val foreignFormats =
    mapOf(
        "AT" to " ?U#{8}",
        "BE" to "#{10}",
        "BG" to "#{9,10}",
        "CY" to "#{8}[A-Z]",
        "CZ" to "#{8,10}",
        "DE" to "#{9}",
        "DK" to "#{8}",
        "EE" to "#{9}",
        "EL" to "#{9}",
        "ES" to " ?[A-Z0-9]#{7}[ -]?[A-Z0-9]",
        "FI" to "#{8}",
        "HR" to "#{11}",
        "HU" to "#{8}",
        "IE" to "#[A-Z0-9+*]#{5}[A-Z]{1,2}",
        "IT" to "#{11}",
        "LT" to "(?:#{12}|#{9})",
        "LU" to "#{8}",
        "LV" to "#{11}",
        "MT" to "#{8}",
        "NL" to "#{9} ?B#{2}",
        "PL" to "#{10}",
        "PT" to "#{9}",
        "RO" to "#{2,10}",
        "SE" to "#{12}",
        "SI" to "#{8}",
        "SK" to "#{10}",
        "XI" to "(?:#{12}|#{9})",
    )

internal val frenchVatRegex = Regex("${VAT_START}FR$DIGIT{11}$VAT_END", RegexOption.IGNORE_CASE)

private val foreignVatRegex =
    Regex(
        foreignFormats.entries.joinToString("|", "$VAT_START(?:", ")$VAT_END") { (country, format) ->
            country + format.replace("#", DIGIT)
        },
    )

private val vatLabel = Regex("(?<!\\p{L})(?:t\\.?v\\.?a|vat|ust|btw|iva|intracom)", RegexOption.IGNORE_CASE)

private const val COUNTRY_LENGTH = 2
private const val FRENCH_KEY_END = 4
private const val KEY_MODULO = 97
private const val KEY_FACTOR = 3
private const val KEY_OFFSET = 12

class VatExtractor : FieldExtractor {
    override val field = FieldType.VAT

    override fun extract(source: SourceText): List<ExtractedValue> =
        source.text
            .lines()
            .flatMap { line -> french(line) + foreign(line) }
            .map { Match(it, compactVat(it)) }
            .toValues(field, source)

    private fun french(line: String): List<String> =
        frenchVatRegex
            .findAll(line)
            .map { it.value }
            .filter { hasFrenchKey(compactVat(it)) }
            .toList()

    /** Without a known key to check, a foreign number needs a label before it on the same line. */
    private fun foreign(line: String): List<String> {
        val label = vatLabel.find(line) ?: return emptyList()
        return foreignVatRegex.findAll(line, label.range.last + 1).map { it.value }.toList()
    }
}

internal fun isVat(value: String): Boolean {
    val compact = compactVat(value)
    return if (compact.startsWith("FR")) {
        frenchVatRegex.matches(compact) && hasFrenchKey(compact)
    } else {
        foreignVatRegex.matches(compact)
    }
}

private fun compactVat(value: String): String = value.filterNot { it in " .-\u00A0\u202F" }.uppercase()

/** Digit keys only: a key with letters is allowed on paper, but reads like an OCR error. */
private fun hasFrenchKey(compact: String): Boolean {
    val key = compact.substring(COUNTRY_LENGTH, FRENCH_KEY_END).toInt()
    val siren = compact.substring(FRENCH_KEY_END).toInt()
    return siren != 0 && key == (KEY_OFFSET + KEY_FACTOR * (siren % KEY_MODULO)) % KEY_MODULO
}
