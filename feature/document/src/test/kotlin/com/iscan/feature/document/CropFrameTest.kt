package com.iscan.feature.document

import com.iscan.core.model.RelativeBox
import org.junit.Assert.assertEquals
import org.junit.Test

class CropFrameTest {
    private val whole = RelativeBox(0f, 0f, 1f, 1f)

    @Test
    fun aCornerResizesTheFrameAndStaysInTheImage() {
        assertEquals(RelativeBox(0.2f, 0f, 0.8f, 1f), dragged(whole, corner = 0, dx = 0.2f, dy = -0.3f))
        assertEquals(RelativeBox(0f, 0f, 1f, 0.5f), dragged(whole, corner = 3, dx = 0.4f, dy = -0.5f))
    }

    @Test
    fun theInsideMovesTheFrameWithoutLeavingTheImage() {
        val half = RelativeBox(0f, 0f, 0.5f, 0.5f)
        assertEquals(RelativeBox(0.5f, 0.1f, 0.5f, 0.5f), dragged(half, corner = null, dx = 0.9f, dy = 0.1f))
    }
}
