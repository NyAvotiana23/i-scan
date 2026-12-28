package com.iscan.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagTest {
    private val clients = Tag(1, "Clients", null)
    private val lyon = Tag(2, "Lyon", 1)
    private val east = Tag(3, "Est", 2)
    private val fairs = Tag(4, "Événements", null)
    private val tags = listOf(fairs, east, lyon, clients)

    @Test
    fun `each tag is followed by its children`() {
        assertEquals(
            listOf("Clients" to 0, "Lyon" to 1, "Est" to 2, "Événements" to 0),
            tags.tree().map { it.tag.name to it.depth },
        )
    }

    @Test
    fun `a tag holds everything under it`() {
        assertEquals(setOf(1L, 2L, 3L), tags.withDescendants(1))
        assertEquals(setOf(4L), tags.withDescendants(4))
        assertEquals("Clients › Lyon › Est", tags.pathOf(east))
    }

    @Test
    fun `lines follow the correction until one is added or removed`() {
        assertEquals(listOf("a", "b"), correctedLines("a\nb", null))
        assertEquals(listOf("a", ""), correctedLines("a\nb", "a\n"))
        assertNull(correctedLines("a\nb", "a\nb\nc"))
    }
}
