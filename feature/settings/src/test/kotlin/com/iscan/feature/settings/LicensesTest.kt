package com.iscan.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicensesTest {
    @Test
    fun `places are counted in bytes, not in characters`() {
        val texts = "Licence déjà lue\nhttps://exemple.fr/licence\n".toByteArray()
        val index = "19:27 Zebra library\n0:19 android library\n"

        val expected =
            listOf(
                License("android library", "Licence déjà lue"),
                License("Zebra library", "https://exemple.fr/licence"),
            )
        val licenses = parseLicenses(index, texts)
        assertEquals(expected, licenses.filter { "library" in it.library })
        assertTrue(licenses.any { it.library == "libphonenumber" })
    }
}
