package com.iscan.core.extraction

import com.iscan.core.model.FieldType

private const val MIN_LABEL_LENGTH = 2

// « wwww. », « vvww. »: the address was misread, the rest of it cannot be trusted.
private val misreadWww = Regex("(?!www\\.)[wv]{2,6}\\.[^.]+\\..+")

class WebsiteExtractor : FieldExtractor {
    override val field = FieldType.WEBSITE

    override fun extract(source: SourceText): List<ExtractedValue> =
        findLinks(source.text)
            .filter(::isWebsite)
            .map { Match(it.raw, it.normalized) }
            .toValues(field, source)
}

internal fun isWebsite(value: String): Boolean = parseLink(value.trim())?.let(::isWebsite) == true

private fun isWebsite(link: Link): Boolean {
    val explicit = link.scheme.isNotEmpty() || link.host.startsWith("www.")
    val name = link.host.removePrefix("www.")
    val known =
        if (explicit) {
            hasKnownTld(name)
        } else {
            hasBareTld(name) && name.substringBefore('.').length >= MIN_LABEL_LENGTH
        }
    return known && '.' in name && !misreadWww.matches(link.host) && socialNetworkOf(link.host) == null
}
