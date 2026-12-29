package com.iscan.feature.library

import com.iscan.core.model.Folder
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderViewTest {
    private val clients = Folder(1, "Clients", parentId = null)
    private val lyon = Folder(2, "Lyon", parentId = 1)
    private val salons = Folder(3, "Salons", parentId = 2)
    private val other = Folder(4, "Autres", parentId = null)

    private fun view(current: Long?) =
        FolderView(listOf(clients, lyon, salons, other), current, places = mapOf(10L to 3L, 11L to 1L, 12L to 4L), 0)

    @Test
    fun countsTheScansOfAFolderAndOfTheFoldersInside() {
        assertEquals(2, view(null).count(1))
        assertEquals(1, view(null).count(2))
    }

    @Test
    fun showsOnlyTheFoldersRightInside() {
        assertEquals(listOf(clients, other), view(null).children)
        assertEquals(listOf(lyon), view(1).children)
        assertEquals(emptyList<Folder>(), view(UNFILED).children)
    }

    @Test
    fun listsEachFolderBelowItsParent() {
        assertEquals(listOf(clients to 0, lyon to 1, salons to 2, other to 0), view(null).tree())
    }
}
