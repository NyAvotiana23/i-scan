package com.iscan.core.export

private val PHONE_NOISE = Regex("""[\s.\-/()\u00A0\u202F]""")
private val FRENCH_INTERNATIONAL = Regex("""(?:\+|00)330?([1-9]\d{8})""")
private val FRENCH_NATIONAL = Regex("""0([1-9]\d{8})""")
private val COMPANY_NUMBER = Regex("""(\d{3})(\d{3})(\d{3})(\d{5})?""")
private const val PAIR = 2

/** Writes a French number as `01 23 45 67 89`. Any other number is returned unchanged. */
internal fun formatPhone(
    value: String,
    region: String,
): String {
    val digits = value.replace(PHONE_NOISE, "")
    // In another region, ten digits starting with 0 are not a French number.
    val match =
        FRENCH_INTERNATIONAL.matchEntire(digits) ?: FRENCH_NATIONAL.matchEntire(digits).takeIf { region == "FR" }
    return match?.let { "0${it.groupValues[1]}".chunked(PAIR).joinToString(" ") } ?: value
}

/** Spaces a SIREN or a SIRET. A value with another length, typed by the user, is returned unchanged. */
internal fun formatCompanyNumber(value: String): String =
    COMPANY_NUMBER
        .matchEntire(value.filterNot { it.isWhitespace() })
        ?.groupValues
        ?.drop(1)
        ?.filter { it.isNotEmpty() }
        ?.joinToString(" ")
        ?: value
