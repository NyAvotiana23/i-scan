package com.iscan.core.extraction

import com.iscan.core.model.FieldType

private const val LOCAL_PART = "[A-Za-z0-9_](?:[A-Za-z0-9._%+-]{0,62}[A-Za-z0-9_+-])?"

// An accented letter next to the match means that the address was cut: « éric@… » is not « ric@… ».
private val emailRegex =
    Regex("(?<![\\p{L}0-9._%+@-])$LOCAL_PART@$HOST(?![\\p{L}0-9@_-]|\\.[\\p{L}0-9])")

class EmailExtractor : FieldExtractor {
    override val field = FieldType.EMAIL

    override fun extract(source: SourceText): List<ExtractedValue> =
        emailRegex
            .findAll(source.text)
            .map { it.value }
            .filter(::isEmail)
            .map { Match(it, it.lowercase()) }
            .toList()
            .toValues(field, source)
}

internal fun isEmail(value: String): Boolean =
    emailRegex.matches(value) && ".." !in value && hasKnownTld(value.substringAfter('@'))
