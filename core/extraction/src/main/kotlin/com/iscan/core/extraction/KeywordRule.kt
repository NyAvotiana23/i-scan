package com.iscan.core.extraction

import com.iscan.core.model.CustomFieldError

private val separators = Regex("(?:$SPACE|[=:–-]|n?$SPACE?[°º])*")
private val anySpaces = Regex("$SPACE+")
private const val KEYWORD_PUNCTUATION = " :-\u00A0\u202F\t"

internal fun compileKeywords(keywords: List<String>): CustomFieldResult {
    val patterns =
        keywords
            .map { fold(it).trim { char -> char in KEYWORD_PUNCTUATION } }
            .filter { keyword -> keyword.any(Char::isLetterOrDigit) }
            // The longest first: « N° de stand » wins over « N° ».
            .sortedByDescending(String::length)
            .map(::keywordPattern)
    if (patterns.isEmpty()) return CustomFieldResult.Invalid(CustomFieldError.NoKeyword)
    val keyword = Regex(patterns.joinToString("|"))
    return CustomFieldResult.Valid { text -> text.lines().mapNotNull { valueAfter(keyword, it) }.distinct() }
}

/** Whole words only: « Stand » does not match « Standard ». */
private fun keywordPattern(keyword: String): String {
    val start = if (keyword.first().isLetterOrDigit()) "(?<![\\p{L}0-9])" else ""
    val end = if (keyword.last().isLetterOrDigit()) "(?![\\p{L}0-9])" else ""
    return start + keyword.split(anySpaces).joinToString("$SPACE+") { Regex.escape(it) } + end
}

private fun valueAfter(
    keyword: Regex,
    line: String,
): String? {
    // Folding may change the length (« œ » gives « oe »), so each folded character keeps its origin.
    val pieces = line.map { fold(it.toString()) }
    val origins = pieces.flatMapIndexed { index, piece -> piece.map { index } }
    val folded = pieces.joinToString("")
    val match = keyword.find(folded) ?: return null
    val start =
        separators
            .matchAt(folded, match.range.last + 1)
            ?.range
            ?.last
            ?.plus(1) ?: (match.range.last + 1)
    return origins.getOrNull(start)?.let { line.substring(it).trim() }?.ifEmpty { null }
}
