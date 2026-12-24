package com.iscan.core.extraction

/** A web address found in a text, before deciding whether it is a site or a social profile. */
internal data class Link(
    val raw: String,
    val scheme: String,
    val host: String,
    val path: String,
) {
    /** Address without scheme, `www.` or final slash: the same site is often printed in several ways. */
    val normalized: String = host.removePrefix("www.") + path.trimEnd('/')
}

private val linkRegex =
    Regex(
        "(?<![\\p{L}0-9@._%+-])(https?://)?($HOST)(?![\\p{L}0-9@_-]|\\.[\\p{L}0-9])(:[0-9]{1,5})?([/?#][^\\s<>\"|]*)?",
        RegexOption.IGNORE_CASE,
    )

// Also covers addresses that OCR broke around the @, whose domain would look like a web site.
// Without a slash before the @, so « tiktok.com/@nom » stays a link.
private val emailLike = Regex("(?<!\\S)[^\\s/]*@$SPACE?\\S+")

private const val TRAILING_PUNCTUATION = ".,;:!?)]}'’»*"

internal fun findLinks(text: String): List<Link> =
    linkRegex
        .findAll(text.blank(emailLike))
        .map(::toLink)
        .toList()

internal fun parseLink(value: String): Link? = findLinks(value).singleOrNull { it.raw == value }

private fun toLink(match: MatchResult): Link {
    val (scheme, host, port, path) = match.destructured
    val raw = match.value.trimEnd { it in TRAILING_PUNCTUATION }
    val cleanPath = path.trimEnd { it in TRAILING_PUNCTUATION }
    return Link(raw, scheme.lowercase(), host.lowercase(), port + cleanPath)
}
