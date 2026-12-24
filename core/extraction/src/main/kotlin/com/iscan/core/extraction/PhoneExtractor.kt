package com.iscan.core.extraction

import com.iscan.core.model.FieldType

private val iban = Regex("(?<![\\p{L}0-9])[A-Z]{2}[0-9]{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,3})?(?![\\p{L}0-9])")

class PhoneExtractor(
    private val phoneNumbers: PhoneNumbers,
) : FieldExtractor {
    override val field = FieldType.PHONE

    // Line by line: a number never continues on the next line, but the library would join them.
    override fun extract(source: SourceText): List<ExtractedValue> =
        withoutCompanyNumbers(source.text)
            .lines()
            .map(::withoutForeignVat)
            .flatMap(phoneNumbers::find)
            .map { (raw, normalized) -> Match(raw, normalized) }
            .toValues(field, source)

    /** « TVA BE 0123.456.789 » also reads as a Belgian phone number. */
    private fun withoutForeignVat(line: String): String =
        foreignVats(line).fold(line) { rest, vat -> rest.replaceRange(vat.range, " ".repeat(vat.value.length)) }

    /** A misread SIRET or VAT number is not a phone number either, so only their shape counts here. */
    private fun withoutCompanyNumbers(text: String): String {
        val cleaned = text.blank(iban).blank(frenchVatRegex).blank(siretRegex)
        return findSirens(cleaned).fold(cleaned) { rest, siren ->
            rest.replaceRange(siren.range, " ".repeat(siren.value.length))
        }
    }
}
