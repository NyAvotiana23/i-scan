package com.iscan.core.extraction

import com.iscan.core.model.RelativeBox
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingOrderTest {
    private fun order(vararg blocks: Pair<String, RelativeBox>) =
        sortForReading(blocks.toList()) { it.second }.map { it.first }

    @Test
    fun `sorts from top to bottom then from left to right`() =
        assertEquals(
            listOf("title", "left", "right", "bottom"),
            order(
                "bottom" to RelativeBox(0.1f, 0.8f, 0.3f, 0.05f),
                "right" to RelativeBox(0.6f, 0.39f, 0.3f, 0.05f),
                "title" to RelativeBox(0.3f, 0.1f, 0.4f, 0.1f),
                "left" to RelativeBox(0.1f, 0.4f, 0.3f, 0.05f),
            ),
        )

    @Test
    fun `a tilted column does not merge into one line`() =
        assertEquals(
            listOf("a", "b", "c"),
            order(
                "c" to RelativeBox(0.1f, 0.18f, 0.2f, 0.05f),
                "b" to RelativeBox(0.2f, 0.14f, 0.2f, 0.05f),
                "a" to RelativeBox(0.3f, 0.10f, 0.2f, 0.05f),
            ),
        )

    @Test
    fun `a tall block is not on the line of a small one`() =
        assertEquals(
            listOf("logo", "name", "phone"),
            order(
                "phone" to RelativeBox(0.0f, 0.7f, 0.2f, 0.05f),
                "name" to RelativeBox(0.0f, 0.2f, 0.2f, 0.05f),
                "logo" to RelativeBox(0.5f, 0.1f, 0.4f, 0.8f),
            ),
        )
}
