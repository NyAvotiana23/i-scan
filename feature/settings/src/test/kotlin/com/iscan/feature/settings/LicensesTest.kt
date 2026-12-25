package com.iscan.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicensesTest {
    @Test
    fun `places are counted in bytes, and a shipped text replaces an address`() {
        val texts = "Licence déjà lue\nhttps://exemple.fr/licence\n".toByteArray()
        val index = "19:27 Zebra library\n0:19 android library\n"

        val expected =
            listOf(
                License("android library", "Licence déjà lue"),
                License("Zebra library", "Copyright Zebra"),
            )
        val licenses = parseLicenses(index, texts, mapOf("Zebra library" to "Copyright Zebra"))
        assertEquals(expected, licenses.filter { "library" in it.library })
        assertTrue(licenses.any { it.library == "libphonenumber" })
    }
}
