package com.iscan.feature.document

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TOLERANCE = 0.01f

class ZoomStateTest {
    private val zoom = ZoomState().apply { viewport = IntSize(100, 200) }

    private fun assertOffset(
        x: Float,
        y: Float,
    ) {
        assertEquals(x, zoom.offset.x, TOLERANCE)
        assertEquals(y, zoom.offset.y, TOLERANCE)
    }

    @Test
    fun keepsThePointUnderTheFingersInPlace() {
        zoom.transform(centroid = Offset(20f, 10f), zoom = 2f, pan = Offset.Zero)

        assertOffset(-20f, -10f)
    }

    @Test
    fun neverLeavesTheImage() {
        zoom.transform(centroid = Offset.Zero, zoom = 2f, pan = Offset(1_000f, -1_000f))

        assertOffset(50f, -100f)
    }

    @Test
    fun togglesBetweenTheWholeImageAndADetail() {
        zoom.toggle(Offset(30f, 30f))
        assertTrue(zoom.isZoomed)

        zoom.toggle()
        assertFalse(zoom.isZoomed)
        assertOffset(0f, 0f)
    }
}
