package com.iscan.core.extraction

import com.iscan.core.model.FieldType

/** Checks a value typed by the user. The result is a warning: it never prevents saving. */
class FormatChecker(
    private val phoneNumbers: PhoneNumbers,
) {
    /** Towns and social profiles have no format to check, so they are never doubtful. */
    fun isDoubtful(
        field: FieldType,
        value: String,
    ): Boolean {
        val text = value.trim()
        return when (field) {
            FieldType.EMAIL -> !isEmail(text)
            FieldType.PHONE -> !phoneNumbers.isValid(text)
            FieldType.WEBSITE -> !isWebsite(text)
            FieldType.SIRET -> !isSiret(numberOf(text))
            FieldType.SIREN -> !isSiren(numberOf(text))
            FieldType.VAT -> !isVat(text)
            FieldType.ADDRESS, FieldType.SOCIAL -> false
        }
    }
}

/** Removes separators only: a letter typed inside a number must stay visible to the check. */
internal fun numberOf(value: String): String {
    val compact = value.filterNot { it in " .-\u00A0\u202F" }
    return if (compact.all { it in '0'..'9' }) compact else ""
}
