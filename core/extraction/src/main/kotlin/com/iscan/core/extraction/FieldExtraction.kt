package com.iscan.core.extraction

/** Entry point of the module: every built-in extractor, for recognized text and for codes. */
class FieldExtraction(
    phoneNumbers: PhoneNumbers,
) {
    private val extractors: List<FieldExtractor> =
        listOf(
            EmailExtractor(),
            PhoneExtractor(phoneNumbers),
            WebsiteExtractor(),
            SiretExtractor(),
            SirenExtractor(),
            VatExtractor(),
            AddressExtractor(),
            SocialExtractor(),
        )
    private val codeParser = CodeParser(phoneNumbers)

    fun fromText(source: SourceText): List<ExtractedValue> = extractors.flatMap { it.extract(source) }

    /** [source] holds the raw content of a QR code: vCard, URL, `mailto:` or `tel:`. */
    fun fromCode(source: SourceText): List<ExtractedValue> = codeParser.parse(source)
}
