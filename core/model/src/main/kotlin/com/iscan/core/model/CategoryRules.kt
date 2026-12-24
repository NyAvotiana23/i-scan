package com.iscan.core.model

import java.text.Normalizer
import java.util.Locale

/** Limits and checks of category settings that need no stored data. */
object CategoryRules {
    val MAX_FACES_RANGE = 1..20
    const val DEFAULT_MAX_FACES = 2

    val PAGES_PER_SESSION_RANGE = 5..50
    const val DEFAULT_PAGES_PER_SESSION = 20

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

            !IDENTIFIER.matches(settings.prefix) -> {
                CategoryError.PrefixInvalid
            }

            !IDENTIFIER.matches(settings.folder) -> {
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

    /** Proposes a prefix and a folder for [name], empty when it has no usable character. */
    fun identifiersFor(name: String): CategoryIdentifiers {
        val prefix = withoutAccents(name).replace(NOT_IDENTIFIER, "-").trim('-')
        val isPlural = prefix.isEmpty() || prefix.last() in PLURAL_ENDINGS
        return CategoryIdentifiers(prefix = prefix, folder = if (isPlural) prefix else "${prefix}s")
    }

    // NFKD also splits ligatures such as "ﬁ"; "œ" and "æ" have no decomposition.
    private fun withoutAccents(text: String): String =
        Normalizer
            .normalize(text, Normalizer.Form.NFKD)
            .replace(MARKS, "")
            .lowercase(Locale.ROOT)
            .replace("œ", "oe")
            .replace("æ", "ae")
}
