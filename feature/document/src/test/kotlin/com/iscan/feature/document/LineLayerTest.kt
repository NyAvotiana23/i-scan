package com.iscan.feature.document

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.iscan.core.ui.testing.sampleLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LineLayerTest {
    private val lines = sampleLines("Dupont", "01 23 45 67 89")

    /** Two lines of 10 pixels, 10 pixels apart. */
    private val boxes = listOf(lines[0] to Rect(100f, 100f, 200f, 110f), lines[1] to Rect(100f, 120f, 200f, 130f))

    private fun lineAt(
        x: Float,
        y: Float,
    ) = nearestLine(boxes, Offset(x, y), minSize = 48f)

    @Test
    fun aSmallLineReactsAroundIt() = assertEquals(lines[0], lineAt(150f, 85f))

    @Test
    fun aLineReactsOnItsWholeOutline() {
        val tall = listOf(lines[0] to Rect(100f, 100f, 400f, 160f))
        assertEquals(lines[0], nearestLine(tall, Offset(75f, 130f), minSize = 48f))
        assertNull(nearestLine(tall, Offset(65f, 130f), minSize = 48f))
    }

    @Test
    fun theNearestLineWinsWhenTwoAreClose() {
        assertEquals(lines[0], lineAt(150f, 113f))
        assertEquals(lines[1], lineAt(150f, 117f))
    }

    @Test
    fun aTapElsewhereChoosesNothing() {
        assertNull(lineAt(150f, 60f))
        assertNull(lineAt(20f, 105f))
    }
}
