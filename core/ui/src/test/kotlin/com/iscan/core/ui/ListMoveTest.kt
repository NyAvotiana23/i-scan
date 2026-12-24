package com.iscan.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ListMoveTest {
    private val list = listOf("a", "b", "c", "d")

    @Test
    fun movesDown() = assertEquals(listOf("b", "c", "a", "d"), list.moved(from = 0, to = 2))

    @Test
    fun movesUp() = assertEquals(listOf("d", "a", "b", "c"), list.moved(from = 3, to = 0))
}
