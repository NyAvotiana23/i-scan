package com.iscan.core.extraction

import com.iscan.core.model.ReadingSettings
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Readable names of section 6 of the specification, used in exports. */
object DocumentNaming {
    const val NO_TEXT = "sans-texte"

    private const val MIN_LETTERS = 3
    private const val NUMBER_DIGITS = 3
    private val notAllowed = Regex("[^a-z0-9]+")
    private val trademarks = Regex("[™®©℠]")

    /** First line with at least 3 letters that is not mostly symbols. [texts] are the parts, in order. */
    fun firstReadableLine(texts: Iterable<String>): String? =
        texts
            .asSequence()
            .flatMap { it.lineSequence() }
            .map(String::trim)
            .firstOrNull(::isReadable)

    /** File form of a label: `a-z`, `0-9` and `-` only. [NO_TEXT] when no Latin letter or digit is left. */
    fun slug(
        label: String?,
        maxLength: Int = ReadingSettings.DEFAULT_LABEL_LENGTH,
    ): String {
        // NFKD also opens ligatures and full-width letters; trademark signs would become letters.
        val plain = Normalizer.normalize(label.orEmpty().replace(trademarks, " "), Normalizer.Form.NFKD)
        val slug = fold(plain).replace(notAllowed, "-").trim('-')
        return shorten(slug, maxLength.coerceIn(ReadingSettings.LABEL_LENGTHS)).ifEmpty { NO_TEXT }
    }

    /** `flyer-001` */
    fun documentId(
        prefix: String,
        number: Int,
    ): String = "$prefix-${padded(number)}"

    /** `20261205_flyer-001_boulangerie-martin`; [slug] comes from [DocumentNaming.slug]. */
    fun documentName(
        date: LocalDate,
        prefix: String,
        number: Int,
        slug: String,
    ): String = "${date.format(DateTimeFormatter.BASIC_ISO_DATE)}_${documentId(prefix, number)}_$slug"

    /** `face-1`, from 1. */
    fun faceName(position: Int): String = "face-$position"

    /** `page-001`, from 1. */
    fun pageName(position: Int): String = "page-${padded(position)}"

    /** `20261205_flyer-001_boulangerie-martin_face-1_image-1.jpg` */
    fun imageFileName(
        documentName: String,
        partName: String,
        image: Int,
    ): String = "${documentName}_${partName}_image-$image.jpg"

    private fun isReadable(line: String): Boolean {
        val symbols = line.count { !it.isLetterOrDigit() && !it.isWhitespace() }
        return line.count(Char::isLetter) >= MIN_LETTERS && line.count(Char::isLetterOrDigit) > symbols
    }

    /** Cuts between two words, unless that would drop more than half of the allowed length. */
    private fun shorten(
        slug: String,
        maxLength: Int,
    ): String {
        if (slug.length <= maxLength) return slug
        val lastDash = slug.lastIndexOf('-', maxLength)
        return slug.take(if (lastDash >= maxLength / 2) lastDash else maxLength).trimEnd('-')
    }

    private fun padded(number: Int): String = number.toString().padStart(NUMBER_DIGITS, '0')
}
