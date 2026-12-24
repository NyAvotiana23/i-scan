package com.iscan.core.extraction

import org.junit.Test

private const val TIMEOUT_MS = 20_000L
private const val LONG = 16_000

/** A text made of noise must neither block the queue nor stop the application. */
class HostileTextTest {
    private val extraction = FieldExtraction(LibPhoneNumbers())

    @Test(timeout = TIMEOUT_MS)
    fun `very long and repetitive texts are read quickly`() {
        val blank = " ".repeat(LONG)
        val texts =
            listOf(
                "a.".repeat(LONG),
                "A-a".repeat(LONG),
                "a".repeat(LONG) + "@" + "b.".repeat(LONG),
                "instagram$blank:$blank@",
                "instagram ".repeat(LONG),
                "Tél$blank".repeat(2) + "732 829 320",
                "732 829 320 ".repeat(LONG / 10),
                "75002 " + "Paris-".repeat(LONG),
                "75002 Paris ".repeat(LONG / 10),
                "TVA BE 0123.456.789 ".repeat(LONG / 10),
            )
        texts.forEach { extraction.fromText(SourceText("face-1", it)) }
    }
}
