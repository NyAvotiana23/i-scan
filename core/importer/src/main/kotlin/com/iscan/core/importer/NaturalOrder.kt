package com.iscan.core.importer

import com.iscan.core.model.CategoryRules

private val CHUNK = Regex("[0-9]+|[^0-9]+")

/** Sorts by name as a person would: `2` before `10`, without case, accents or leading zeros. */
fun List<ImportFile>.sortedNaturally(): List<ImportFile> =
    // Keys are built once per file, because removing accents is slow.
    map { NaturalName(it.name) to it }.sortedBy { it.first }.map { it.second }

/** File name with a natural order. */
internal class NaturalName(
    private val raw: String,
) : Comparable<NaturalName> {
    // Without its extension, so that "scan.jpg" comes before "scan 2.jpg".
    private val base = chunksOf(raw.substringBeforeLast('.'))
    private val full = chunksOf(raw)

    override fun compareTo(other: NaturalName): Int = ORDER.compare(this, other)

    private companion object {
        // The raw name comes last, only to give the same order every time.
        val ORDER =
            Comparator<NaturalName> { a, b -> compareChunks(a.base, b.base) }
                .thenComparing { a, b -> compareChunks(a.full, b.full) }
                .thenBy { it.raw }

        fun chunksOf(name: String): List<String> =
            CHUNK.findAll(CategoryRules.comparableName(name)).map { it.value }.toList()

        fun compareChunks(
            a: List<String>,
            b: List<String>,
        ): Int =
            a.zip(b).firstNotNullOfOrNull { (x, y) -> compareChunk(x, y).takeIf { it != 0 } }
                ?: a.size.compareTo(b.size)

        fun compareChunk(
            a: String,
            b: String,
        ): Int {
            if (!a.first().isAsciiDigit() || !b.first().isAsciiDigit()) return a.compareTo(b)
            // Compared as text: a number in a file name can be longer than any integer type.
            val x = a.trimStart('0')
            val y = b.trimStart('0')
            return compareValuesBy(x, y, { it.length }, { it })
        }

        fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
    }
}
