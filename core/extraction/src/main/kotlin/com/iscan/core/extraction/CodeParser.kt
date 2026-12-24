package com.iscan.core.extraction

import com.iscan.core.model.FieldType
import java.net.URLDecoder

/** Reads the QR codes that carry contact details. Any other content gives no value. */
internal class CodeParser(
    private val phoneNumbers: PhoneNumbers,
) {
    private val addressExtractor = AddressExtractor()

    fun parse(source: SourceText): List<ExtractedValue> {
        val content = source.text.trim()
        val scheme = content.substringBefore(':', "").lowercase()
        val values =
            when {
                scheme == "begin" && content.contains("VCARD", ignoreCase = true) -> vCard(content, source.id)
                scheme == "mailto" -> mailto(content, source.id)
                scheme == "tel" -> phone(content.substringAfter(':').substringBefore(';'), source.id)
                else -> link(content, source.id)
            }
        return values.distinctValues()
    }

    private fun vCard(
        content: String,
        sourceId: String,
    ): List<ExtractedValue> =
        parseVCard(content).flatMap { (name, value) ->
            when (name) {
                "EMAIL" -> email(value.removePrefix("mailto:"), sourceId)
                "TEL" -> phone(value.removePrefix("tel:").substringBefore(';'), sourceId)
                "URL", "X-SOCIALPROFILE" -> link(value, sourceId)
                "ADR" -> address(value, sourceId)
                else -> emptyList()
            }
        }

    private fun mailto(
        content: String,
        sourceId: String,
    ): List<ExtractedValue> =
        content
            .substringAfter(':')
            .substringBefore('?')
            .split(',')
            .flatMap { email(percentDecode(it), sourceId) }

    private fun email(
        value: String,
        sourceId: String,
    ): List<ExtractedValue> = EmailExtractor().extract(SourceText(sourceId, value.trim()))

    private fun phone(
        value: String,
        sourceId: String,
    ): List<ExtractedValue> =
        phoneNumbers.find(percentDecode(value).trim()).map { (raw, normalized) ->
            ExtractedValue(FieldType.PHONE, raw, normalized, sourceId)
        }

    /** The content of a code is exact, so a complete URL is accepted whatever its top-level domain. */
    private fun link(
        value: String,
        sourceId: String,
    ): List<ExtractedValue> {
        val address = value.trim()
        val link = findLinks(address).singleOrNull { address.startsWith(it.raw) } ?: return emptyList()
        val field =
            when {
                isProfile(link) -> FieldType.SOCIAL
                socialNetworkOf(link.host) != null -> null
                link.scheme.isNotEmpty() || isWebsite(link.raw) -> FieldType.WEBSITE
                else -> null
            }
        // The identifier of a profile has no case, unlike the path of a site.
        val normalized = if (field == FieldType.SOCIAL) link.normalized.lowercase() else link.normalized
        return listOfNotNull(field?.let { ExtractedValue(it, address, normalized, sourceId) })
    }

    /** ADR: post box; extension; street; town; region; postal code; country. */
    private fun address(
        value: String,
        sourceId: String,
    ): List<ExtractedValue> {
        val parts = value.split(';').map(String::trim)
        val country = fold(parts.getOrElse(ADR_COUNTRY) { "" })
        if (country !in frenchCountryNames) return emptyList()
        // Typed by hand, so the town may be in lower case, which the extractor does not accept.
        val town = parts.getOrElse(ADR_TOWN) { "" }.replaceFirstChar(Char::uppercase)
        val postalCode = parts.getOrElse(ADR_POSTAL_CODE) { "" }
        return addressExtractor.extract(SourceText(sourceId, "$postalCode $town"))
    }

    private companion object {
        const val ADR_TOWN = 3
        const val ADR_POSTAL_CODE = 5
        const val ADR_COUNTRY = 6
        val frenchCountryNames = setOf("", "france", "fr")
    }
}

private val percentEscape = Regex("(?:%[0-9A-Fa-f]{2})+")

/** Only decodes complete escapes, so a stray `%` never fails, and `+` stays a plus sign. */
private fun percentDecode(value: String): String =
    value.replace(percentEscape) { URLDecoder.decode(it.value, Charsets.UTF_8.name()) }
