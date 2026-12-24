package com.iscan.core.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPreviewTest {
    private val files = ('a'..'e').map { sampleImage("$it") }

    /** Documents `[a, b]`, `[c, d]` and `[e]`, with identifiers 0, 1 and 2. */
    private val preview = groupFiles(files, faces(), Grouping.ImagesPerDocument(2)).value()

    private fun page(index: Int) = files[index].pages.single()

    @Test
    fun `documents can be reordered`() {
        assertEquals(listOf(2, 0, 1), preview.reorderDocuments(listOf(2, 0, 1)).documents.map { it.id })
        // An order that forgets, repeats or invents a document is outdated.
        for (ids in listOf(listOf(0, 1), listOf(0, 0, 1), listOf(0, 1, 3))) {
            assertEquals(preview, preview.reorderDocuments(ids))
        }
    }

    @Test
    fun `pages can be reordered in their document`() {
        assertEquals(
            listOf(listOf("b", "a"), listOf("c", "d"), listOf("e")),
            preview.reorderPages(0, listOf(page(1), page(0))).names,
        )
        assertEquals(preview, preview.reorderPages(0, listOf(page(1))))
        assertEquals(preview, preview.reorderPages(0, listOf(page(1), page(2))))
    }

    @Test
    fun `a document can be split`() {
        val split = preview.split(0, atIndex = 1)

        assertEquals(listOf(listOf("a"), listOf("b"), listOf("c", "d"), listOf("e")), split.names)
        assertEquals(listOf(0, 3, 1, 2), split.documents.map { it.id })
        assertEquals(preview, preview.split(0, atIndex = 0))
        assertEquals(preview, preview.split(0, atIndex = 2))
    }

    @Test
    fun `documents can be merged within the face limit`() {
        val singles = groupFiles(files, faces(), Grouping.OneFilePerDocument).value()

        assertEquals(
            listOf(listOf("a"), listOf("b", "d"), listOf("c"), listOf("e")),
            singles.merge(setOf(3, 1)).value().names,
        )
        assertEquals(GroupingError.FaceLimitExceeded(limit = 2, count = 3), preview.merge(setOf(0, 2)).error())
        assertEquals(preview, preview.merge(setOf(1)).value())
    }

    @Test
    fun `merging has no limit in a category with pages`() {
        val singles = groupFiles(files, pages, Grouping.OneFilePerDocument).value()

        assertEquals(listOf(listOf("a", "b", "c", "d", "e")), singles.merge((0..4).toSet()).value().names)
    }

    @Test
    fun `documents and pages can be removed`() {
        assertEquals(listOf(listOf("a", "b"), listOf("e")), preview.removeDocument(1).names)
        assertEquals(listOf(listOf("b"), listOf("c", "d"), listOf("e")), preview.removePage(page(0)).names)
        assertFalse(
            preview
                .removePage(page(0))
                .documents
                .first()
                .isIncomplete,
        )
        // The last page takes its document with it.
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), preview.removePage(page(4)).names)
    }

    @Test
    fun `a change on something already removed does nothing`() {
        val removed = preview.removeDocument(1)

        assertEquals(removed, removed.removeDocument(1))
        assertEquals(removed, removed.reorderDocuments(listOf(1, 0, 2)))
        assertEquals(removed, removed.split(1, atIndex = 1))
        assertEquals(removed, removed.removePage(page(2)))
    }

    @Test
    fun `an identifier is never given again`() {
        val restored = preview.removeDocument(2).restore(files[4]).value()

        assertEquals(listOf(0, 1, 3), restored.documents.map { it.id })
    }

    @Test
    fun `a removed file comes back once`() {
        val removed = preview.removePage(page(0))

        assertEquals(
            listOf(listOf("b"), listOf("c", "d"), listOf("e"), listOf("a")),
            removed.restore(files[0]).value().names,
        )
        assertEquals(removed, removed.restore(files[1]).value())
    }

    @Test
    fun `a restored pdf respects the face limit`() {
        val long = samplePdf("p.pdf", 3)

        assertEquals(GroupingError.PdfSplitRequired(listOf(long), 1..2), preview.restore(long).error())
        assertEquals(
            listOf(listOf("p.pdf#1", "p.pdf#2"), listOf("p.pdf#3")),
            preview
                .restore(long, pdfPagesPerDocument = 2)
                .value()
                .names
                .takeLast(2),
        )
        // Two missing pages fit in one document.
        val partial = preview.restore(long, pdfPagesPerDocument = 1).value()
        val withoutTwo = partial.removePage(long.pages[0]).removePage(long.pages[2])
        assertEquals(
            listOf("p.pdf#1", "p.pdf#3"),
            withoutTwo
                .restore(long)
                .value()
                .names
                .last(),
        )
    }
}
