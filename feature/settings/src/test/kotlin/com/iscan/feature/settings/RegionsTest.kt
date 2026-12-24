package com.iscan.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionsTest {
    @Test
    fun startsWithTheDefaultCountry() = assertEquals("FR", regions("").first())

    @Test
    fun ignoresCaseAndAccents() {
        assertTrue("SN" in regions("senegal"))
        assertEquals(listOf("BE"), regions(" BELGIQUE "))
    }
}
