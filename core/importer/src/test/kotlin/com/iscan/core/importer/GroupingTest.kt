package com.iscan.core.importer

import com.iscan.core.model.Organization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupingTest {
    private val a = sampleImage("a.jpg")
    private val b = sampleImage("b.jpg")
    private val c = sampleImage("c.jpg")

    @Test
    fun `a hundred images front and back give fifty documents in order`() {
        val files = (1..100).map { sampleImage("scan $it.jpg") }.shuffled().sortedNaturally()

        val preview = groupFiles(files, faces(), Grouping.ImagesPerDocument(2)).value()

        assertEquals((1..100 step 2).map { listOf("scan $it.jpg", "scan ${it + 1}.jpg") }, preview.names)
        assertTrue(preview.documents.none { it.isIncomplete })
    }

    @Test
    fun `one file gives one document`() {
        assertEquals(
            listOf(listOf("a.jpg"), listOf("b.jpg")),
            groupFiles(listOf(a, b), faces(), Grouping.OneFilePerDocument).value().names,
        )
    }

    @Test
    fun `an incomplete last group is marked`() {
        val preview = groupFiles(listOf(a, b, c), faces(), Grouping.ImagesPerDocument(2)).value()

        assertEquals(listOf(listOf("a.jpg", "b.jpg"), listOf("c.jpg")), preview.names)
        assertEquals(listOf(false, true), preview.documents.map { it.isIncomplete })
    }

    @Test
    fun `the number of images per document stays between two and the face limit`() {
        val expected = GroupingError.ImagesPerDocumentOutOfRange(2..3)
        for (count in listOf(0, 1, 4)) {
            assertEquals(expected, groupFiles(listOf(a), faces(3), Grouping.ImagesPerDocument(count)).error())
        }
        val single = groupFiles(listOf(a), faces(1), Grouping.ImagesPerDocument(2)).error()
        assertTrue((single as GroupingError.ImagesPerDocumentOutOfRange).allowed.isEmpty())
        assertEquals(1, groupFiles(listOf(a), pages, Grouping.ImagesPerDocument(30)).value().documents.size)
    }

    @Test
    fun `everything in one document respects the face limit`() {
        val files = listOf(a, b, c)
        assertEquals(1, groupFiles(files, pages, Grouping.AllInOneDocument).value().documents.size)
        assertEquals(1, groupFiles(files, faces(3), Grouping.AllInOneDocument).value().documents.size)
        assertEquals(
            GroupingError.FaceLimitExceeded(limit = 2, count = 3),
            groupFiles(files, faces(), Grouping.AllInOneDocument).error(),
        )
    }

    @Test
    fun `a pdf gives one document in a category with pages`() {
        val preview = groupFiles(listOf(samplePdf("book.pdf", 200)), pages, Grouping.OneFilePerDocument).value()

        assertEquals(1, preview.documents.size)
        assertEquals(
            (0..199).toList(),
            preview.documents
                .single()
                .pages
                .map { it.index },
        )
    }

    @Test
    fun `a pdf within the face limit gives one document`() {
        assertEquals(
            listOf(listOf("p.pdf#1", "p.pdf#2")),
            groupFiles(listOf(samplePdf("p.pdf", 2)), faces(), Grouping.OneFilePerDocument).value().names,
        )
    }

    @Test
    fun `a pdf above the face limit must be split`() {
        val long = samplePdf("p.pdf", 5)
        val files = listOf(a, long)

        assertEquals(
            GroupingError.PdfSplitRequired(listOf(long), 1..2),
            groupFiles(files, faces(), Grouping.OneFilePerDocument).error(),
        )
        assertEquals(
            GroupingError.PdfSplitOutOfRange(1..2),
            groupFiles(files, faces(), Grouping.OneFilePerDocument, pdfPagesPerDocument = 3).error(),
        )
        val preview = groupFiles(files, faces(), Grouping.OneFilePerDocument, pdfPagesPerDocument = 2).value()
        assertEquals(
            listOf(listOf("a.jpg"), listOf("p.pdf#1", "p.pdf#2"), listOf("p.pdf#3", "p.pdf#4"), listOf("p.pdf#5")),
            preview.names,
        )
        assertEquals(listOf(false, false, false, true), preview.documents.map { it.isIncomplete })
    }

    @Test
    fun `a pdf between images stays apart and ends their group`() {
        val files = listOf(a, samplePdf("p.pdf", 1), b, c)

        val preview = groupFiles(files, faces(), Grouping.ImagesPerDocument(2)).value()

        assertEquals(listOf(listOf("a.jpg"), listOf("p.pdf#1"), listOf("b.jpg", "c.jpg")), preview.names)
        assertEquals(listOf(true, false, false), preview.documents.map { it.isIncomplete })
    }

    @Test
    fun `images and pdf pages follow each other in a single document`() {
        assertEquals(
            listOf(listOf("a.jpg", "p.pdf#1", "p.pdf#2", "b.jpg")),
            groupFiles(listOf(a, samplePdf("p.pdf", 2), b), pages, Grouping.AllInOneDocument).value().names,
        )
    }

    @Test
    fun `no file gives no document`() {
        val groupings = listOf(Grouping.OneFilePerDocument, Grouping.ImagesPerDocument(2), Grouping.AllInOneDocument)
        for (grouping in groupings) {
            assertTrue(groupFiles(emptyList(), faces(), grouping).value().documents.isEmpty())
        }
    }

    @Test
    fun `the default grouping depends on the organization`() {
        val book = samplePdf("p.pdf", 9)
        assertEquals(Grouping.OneFilePerDocument, Grouping.defaultFor(Organization.FACES, listOf(a, b)))
        assertEquals(Grouping.AllInOneDocument, Grouping.defaultFor(Organization.PAGES, listOf(a, b)))
        assertEquals(Grouping.AllInOneDocument, Grouping.defaultFor(Organization.PAGES, listOf(a, book)))
        assertEquals(Grouping.OneFilePerDocument, Grouping.defaultFor(Organization.PAGES, listOf(book, book)))
    }
}
