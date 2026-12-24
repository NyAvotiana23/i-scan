package com.iscan.core.extraction

// A line that starts with a space continues the previous one.
private val foldedLine = Regex("\\r?\\n[ \\t]")
private val quotedPrintableBreak = Regex("=\\r?\\n")
private val quotedPrintableBytes = Regex("(?:=[0-9A-Fa-f]{2})+")
private val vCardEscape = Regex("\\\\([,;:\\\\])")
private const val HEX = 16

/** Properties of a vCard 2.1, 3.0 or 4.0: upper-case name without group or parameters, then value. */
internal fun parseVCard(content: String): List<Pair<String, String>> {
    val quotedPrintable = content.contains("QUOTED-PRINTABLE", ignoreCase = true)
    val unfolded = content.replace(foldedLine, "")
    val text = if (quotedPrintable) unfolded.replace(quotedPrintableBreak, "") else unfolded
    return text.lines().mapNotNull(::parseProperty)
}

private fun parseProperty(line: String): Pair<String, String>? {
    val separator = line.indexOf(':')
    if (separator <= 0) return null
    val header = line.substring(0, separator).uppercase()
    val value = line.substring(separator + 1)
    val decoded = if ("QUOTED-PRINTABLE" in header) decodeQuotedPrintable(value) else value
    return header.substringBefore(';').substringAfterLast('.') to decoded.replace(vCardEscape, "$1").trim()
}

private fun decodeQuotedPrintable(value: String): String =
    value.replace(quotedPrintableBytes) { match ->
        val bytes =
            match.value
                .split('=')
                .drop(1)
                .map { it.toInt(HEX).toByte() }
        String(bytes.toByteArray(), Charsets.UTF_8)
    }
