package com.iscan.core.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class SampleSizeTest {
    @Test
    fun `only images above the limit are decoded smaller`() {
        assertEquals(1, sampleSizeFor(6_000, 4_000, maxPixels = 24_000_000))
        assertEquals(2, sampleSizeFor(6_001, 4_000, maxPixels = 24_000_000))
        assertEquals(4, sampleSizeFor(16_000, 12_000, maxPixels = 24_000_000))
    }
}
