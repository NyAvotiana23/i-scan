package com.iscan.core.extraction

import com.iscan.core.model.FieldType

private const val SEPARATOR = "[ .\\u00A0\\u202F-]{0,2}"
private const val SIREN_DIGITS = "[0-9]{3}$SEPARATOR[0-9]{3}$SEPARATOR[0-9]{3}"
private const val NIC_DIGITS = "(?:[0-9]{5}|[0-9]{3}$SEPARATOR[0-9]{2}|[0-9]{2}$SEPARATOR[0-9]{3})"

// Neighbouring digits belong to a longer number: phone, VAT, IBAN… « (0) » announces a phone number.
private const val NUMBER_START = "(?<![\\p{L}0-9+])(?<![0-9][ .\\u00A0\\u202F-])(?<!0\\)[ ]?)"
private const val NUMBER_END = "(?![\\p{L}0-9]|[ .\\u00A0\\u202F-][0-9])"

internal val siretRegex = Regex("$NUMBER_START$SIREN_DIGITS$SEPARATOR$NIC_DIGITS$NUMBER_END")
private val sirenRegex = Regex("$NUMBER_START$SIREN_DIGITS$NUMBER_END")

private val phoneLabel =
    Regex(
        "(?:(?<!\\p{L})(?:t[ée]l[\\p{L}]*|phone|mobile?|port(?:able)?|fax|gsm|whatsapp)" +
            "|[☎✆📞📱]|(?<!\\p{L})[TMFP](?=\\s{0,3}[.:]))[\\s.:/°-]{0,8}$",
        RegexOption.IGNORE_CASE,
    )

private const val LABEL_LENGTH = 30
private const val SIREN_LENGTH = 9
private const val SIRET_LENGTH = 14
private const val LUHN_MODULO = 10
private const val LA_POSTE_SIREN = "356000000"
private const val LA_POSTE_MODULO = 5

class SiretExtractor : FieldExtractor {
    override val field = FieldType.SIRET

    override fun extract(source: SourceText): List<ExtractedValue> =
        siretRegex
            .findAll(source.text)
            .map { Match(it.value, it.value.digits()) }
            .filter { isSiret(it.normalized) }
            .toList()
            .toValues(field, source)
}

class SirenExtractor : FieldExtractor {
    override val field = FieldType.SIREN

    override fun extract(source: SourceText): List<ExtractedValue> =
        findSirens(source.text).map { Match(it.value, it.value.digits()) }.toValues(field, source)
}

/** Nine digits announced as a phone number are left to [PhoneExtractor], even when Luhn accepts them. */
internal fun findSirens(text: String): List<MatchResult> =
    sirenRegex
        .findAll(text)
        .filter { isSiren(it.value.digits()) }
        .filterNot { phoneLabel.containsMatchIn(before(text, it.range.first)) }
        .toList()

/** The end of the line before [position]: searching it all for each number would take too long. */
private fun before(
    text: String,
    position: Int,
): String = text.substring((position - LABEL_LENGTH).coerceAtLeast(0), position).substringAfterLast('\n')

internal fun isSiren(digits: String): Boolean =
    digits.length == SIREN_LENGTH && digits.any { it != '0' } && passesLuhn(digits)

/**
 * The SIREN inside a SIRET has its own Luhn key: checking both rejects most misread numbers.
 *
 * La Poste is the only exception to Luhn: the sum of the digits is a multiple of 5 instead. Sources, both from
 * the French State: annuaire-entreprises-data-gouv-fr/site (siren-and-siret.ts) for the exception, and
 * betagouv/signalconso-siret-extractor (siret.ts) for the sum. The head office still follows Luhn.
 */
internal fun isSiret(digits: String): Boolean =
    digits.length == SIRET_LENGTH &&
        isSiren(digits.take(SIREN_LENGTH)) &&
        (passesLuhn(digits) || isLaPosteSiret(digits))

private fun isLaPosteSiret(digits: String): Boolean =
    digits.startsWith(LA_POSTE_SIREN) && digits.sumOf { it.digitToInt() } % LA_POSTE_MODULO == 0

private fun passesLuhn(digits: String): Boolean =
    digits.reversed().withIndex().sumOf { (index, char) ->
        val value = char.digitToInt() * (index % 2 + 1)
        value / LUHN_MODULO + value % LUHN_MODULO
    } % LUHN_MODULO == 0
