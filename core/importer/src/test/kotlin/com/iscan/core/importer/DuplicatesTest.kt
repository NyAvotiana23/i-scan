package com.iscan.core.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class DuplicatesTest {
    private val new = sampleImage("new.jpg")
    private val known = sampleImage("known.jpg")
    private val copy = sampleImage("copy.jpg").copy(sha256 = new.sha256)
    private val files = listOf(new, known, copy)
    private val duplicates = findDuplicates(files, setOf(known.sha256))

    @Test
    fun `known files and copies in the batch are found`() {
        assertEquals(
            mapOf(known.uri to DuplicateKind.ALREADY_IMPORTED, copy.uri to DuplicateKind.REPEATED_IN_BATCH),
            duplicates,
        )
    }

    @Test
    fun `duplicates are left out unless the user wants them`() {
        assertEquals(listOf(new), files.withoutDuplicates(duplicates))
        assertEquals(listOf(new, copy), files.withoutDuplicates(duplicates, reinstated = setOf(copy.uri)))
    }
}
