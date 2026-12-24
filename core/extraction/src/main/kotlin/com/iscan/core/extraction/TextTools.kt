package com.iscan.core.extraction

import java.text.Normalizer
/*
 * Regular expressions of this module run on the JVM (tests) and on Android (ICU engine), where
 * \d, \w and \s also match non-ASCII characters. Digits are therefore always written [0-9].
 * ICU also reads a set that starts with a colon as a POSIX class, so a colon never comes first.
 */

/** Spaces that OCR and web pages produce inside a line. */
internal const val SPACE = "[ \\t\\u00A0\\u202F]"

private val diacritics = Regex("\\p{Mn}+")

/** Letters that Unicode does not decompose into a base letter and an accent. */
private val specialLetters =
    mapOf(
        'œ' to "oe",
        'æ' to "ae",
        'ß' to "ss",
        'ø' to "o",
        'đ' to "d",
        'ð' to "d",
        'ł' to "l",
        'þ' to "th",
        'ı' to "i",
    )

/** Lower case without accents: « Hôtel Cœur » becomes « hotel coeur ». */
internal fun fold(text: String): String =
    Normalizer
        .normalize(text, Normalizer.Form.NFD)
        .replace(diacritics, "")
        .lowercase()
        // Lower-casing « İ » brings a combining dot back.
        .replace(diacritics, "")
        .map { specialLetters[it] ?: it.toString() }
        .joinToString("")

/** Replaces matches with spaces, so that positions and neighbours stay the same. */
internal fun String.blank(pattern: Regex): String = replace(pattern) { " ".repeat(it.value.length) }

internal fun String.digits(): String = filter { it in '0'..'9' }
