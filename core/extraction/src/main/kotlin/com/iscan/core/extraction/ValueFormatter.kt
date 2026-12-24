package com.iscan.core.extraction

import com.iscan.core.model.FieldType

private const val GROUP = 3
private const val SIREN_LENGTH = 9
private const val SIRET_LENGTH = 14

/** Spreadsheet form of a value: the spaces keep Excel from turning it into a number. */
class ValueFormatter(
    private val phoneNumbers: PhoneNumbers,
) {
    /** A value that does not have the expected form is returned unchanged. */
    fun format(
        field: FieldType,
        value: String,
    ): String =
        when (field) {
            FieldType.PHONE -> phoneNumbers.format(value)
            FieldType.SIRET -> spaced(value, SIRET_LENGTH)
            FieldType.SIREN -> spaced(value, SIREN_LENGTH)
            else -> value
        }

    /** `73282932000074` becomes `732 829 320 00074`. */
    private fun spaced(
        value: String,
        length: Int,
    ): String {
        val digits = numberOf(value)
        if (digits.length != length) return value
        val siren = digits.take(SIREN_LENGTH).chunked(GROUP)
        return (siren + digits.drop(SIREN_LENGTH)).filter(String::isNotEmpty).joinToString(" ")
    }
}
