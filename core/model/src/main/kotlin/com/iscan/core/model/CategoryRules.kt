package com.iscan.core.model

import java.text.Normalizer
import java.util.Locale

/** Limits and checks of category settings that need no stored data. */
object CategoryRules {
    val MAX_FACES_RANGE = 1..20
    const val DEFAULT_MAX_FACES = 2

    /** Faces that the scanner takes at once. A document has no limit: the scanner can be opened again. */
    const val FACES_PER_SCAN = 50

    val PAGES_PER_SESSION_RANGE = 5..50
    const val DEFAULT_PAGES_PER_SESSION = 20

    /** Prefix and folder start every exported path, whose length is limited on Windows. */
    const val MAX_IDENTIFIER_LENGTH = 30

    /** Names that Windows refuses for a file or a folder. */
    private val RESERVED_NAMES = Regex("con|prn|aux|nul|com[0-9]|lpt[0-9]")
    private const val RESERVED_SUFFIX = "-doc"

    private val IDENTIFIER = Regex("[a-z0-9]+(-+[a-z0-9]+)*")
    private val MARKS = Regex("\\p{Mn}+")
    private val SPACES = Regex("\\s+")
    private val NOT_IDENTIFIER = Regex("[^a-z0-9]+")
    private val PLURAL_ENDINGS = setOf('s', 'x', 'z')

    /** Returns the first problem found in [settings], or null when they are valid on their own. */
    fun validate(settings: CategorySettings): CategoryError? =
        when {
            settings.name.isBlank() -> {
                CategoryError.NameBlank
            }

            !isIdentifier(settings.prefix) -> {
                CategoryError.PrefixInvalid
            }

            !isIdentifier(settings.folder) -> {
                CategoryError.FolderInvalid
            }

            settings.maxFaces !in MAX_FACES_RANGE -> {
                CategoryError.MaxFacesOutOfRange(MAX_FACES_RANGE)
            }

            settings.pagesPerSession !in PAGES_PER_SESSION_RANGE -> {
                CategoryError.PagesPerSessionOutOfRange(PAGES_PER_SESSION_RANGE)
            }

            else -> {
                null
            }
        }

    /** Returns the form of [name] used to compare two names without case, accents or extra spaces. */
    fun comparableName(name: String): String = withoutAccents(name).trim().replace(SPACES, " ")

    /** Proposes a valid prefix and folder for [name], empty when it has no usable character. */
    fun identifiersFor(name: String): CategoryIdentifiers {
        val slug = withoutAccents(name).replace(NOT_IDENTIFIER, "-").trim('-')
        val prefix = limited(if (RESERVED_NAMES.matches(slug)) slug + RESERVED_SUFFIX else slug)
        val isPlural = prefix.isEmpty() || prefix.last() in PLURAL_ENDINGS
        return CategoryIdentifiers(prefix = prefix, folder = if (isPlural) prefix else limited(prefix, "s"))
    }

    /** Joins [base] and [suffix], shortening [base] when the result would be too long. */
    fun limited(
        base: String,
        suffix: String = "",
    ): String = base.take(MAX_IDENTIFIER_LENGTH - suffix.length).trimEnd('-') + suffix

    private fun isIdentifier(text: String): Boolean =
        text.length <= MAX_IDENTIFIER_LENGTH && IDENTIFIER.matches(text) && !RESERVED_NAMES.matches(text)

    // NFKD also splits ligatures such as "ﬁ"; "œ" and "æ" have no decomposition.
    private fun withoutAccents(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFKD)
            .replace(MARKS, "")
            .lowercase(Locale.ROOT)
            .replace("œ", "oe")
            .replace("æ", "ae")
}
