package com.iscan.buildlogic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AppVersionTest {
    @Test
    fun `computes the code from major, minor and patch`() {
        assertEquals(1, versionCodeOf("0.0.1"))
        assertEquals(100, versionCodeOf("0.1.0"))
        assertEquals(10_000, versionCodeOf("1.0.0"))
        assertEquals(19_999, versionCodeOf("1.99.99"))
        assertEquals(123_456, versionCodeOf("12.34.56"))
    }

    @Test
    fun `rejects anything that is not a strict version`() {
        val invalid =
            listOf(
                "",
                "1",
                "1.0",
                "1.0.0.0",
                "v1.0.0",
                "1.100.0",
                "1.0.100",
                "01.0.0",
                "1.00.0",
                "1.0.0-rc1",
                "-1.0.0",
                "1.0.0\n",
                " 1.0.0",
                "0.0.0",
                "100000.0.0",
            )
        invalid.forEach { name ->
            assertThrows("'$name' should be rejected", IllegalArgumentException::class.java) {
                versionCodeOf(name)
            }
        }
    }
}
