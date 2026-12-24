package com.iscan.core.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {
    private fun assertSorted(vararg expected: String) {
        assertEquals(
            expected.toList(),
            expected
                .reversed()
                .map(::sampleImage)
                .sortedNaturally()
                .map { it.name },
        )
        assertEquals(
            expected.toList(),
            expected
                .toList()
                .shuffled()
                .map(::sampleImage)
                .sortedNaturally()
                .map { it.name },
        )
    }

    @Test
    fun `numbers follow their value`() = assertSorted("scan 1.jpg", "scan 2.jpg", "scan 10.jpg", "scan 100.jpg")

    @Test
    fun `several numbers are compared one after the other`() =
        assertSorted("p2-1.jpg", "p2-9.jpg", "p2-10.jpg", "p10-1.jpg")

    @Test
    fun `case and accents are ignored`() = assertSorted("Écran 1.png", "ecran 2.png", "ÉCRAN 3.png", "zone.png")

    @Test
    fun `leading zeros do not change the value`() = assertSorted("img001.jpg", "img2.jpg", "img03.jpg", "img0010.jpg")

    @Test
    fun `equal values keep a stable order`() = assertSorted("img01.jpg", "img1.jpg", "img2.jpg")

    @Test
    fun `numbers longer than any integer are compared`() =
        assertSorted("9.jpg", "${"9".repeat(29)}8.jpg", "${"9".repeat(30)}.jpg", "1${"0".repeat(40)}.jpg")

    @Test
    fun `a name without number comes before its copies`() = assertSorted("scan.jpg", "scan 2.jpg", "scan 10.jpg")

    @Test
    fun `the end of a name after a dot is compared too`() = assertSorted("v1.2", "v1.10")

    @Test
    fun `digits come before letters`() = assertSorted("", "2.jpg", "a.jpg")
}
