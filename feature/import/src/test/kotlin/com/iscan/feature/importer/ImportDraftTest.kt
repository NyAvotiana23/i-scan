package com.iscan.feature.importer

import com.iscan.core.importer.DuplicateKind
import com.iscan.core.importer.FailedFile
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.GroupingError
import com.iscan.core.importer.ImportError
import com.iscan.core.importer.ImportFile
import com.iscan.core.importer.sampleImage
import com.iscan.core.importer.samplePdf
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.ui.testing.sampleCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class ImportDraftTest {
    private val cards = sampleCategory(1, "Carte")
    private val books = sampleCategory(2, "Livre", Organization.PAGES)
    private val a = sampleImage("a.jpg")
    private val b = sampleImage("b.jpg")
    private val c = sampleImage("c.jpg")
    private val pairs = Grouping.ImagesPerDocument(2)

    private fun draftOf(
        vararg files: ImportFile,
        known: Set<String> = emptySet(),
    ) = ImportDraft().withFiles(files.toList(), emptyList(), known)

    private val ImportDraft.names: List<List<String>>
        get() =
            preview?.documents.orEmpty().map { draft -> draft.pages.map { "${it.file.name}${it.index}" } }

    @Test
    fun `files are sorted and grouped by default for the category`() {
        val draft = draftOf(c, a, b)

        assertEquals(listOf(listOf("a.jpg0"), listOf("b.jpg0"), listOf("c.jpg0")), draft.withCategory(cards).names)
        assertEquals(listOf(listOf("a.jpg0", "b.jpg0", "c.jpg0")), draft.withCategory(books).names)
    }

    @Test
    fun `a duplicate is left out until the user brings it back in its place`() {
        val draft = draftOf(a, b, c, known = setOf(b.sha256)).withCategory(cards).withGrouping(pairs, cards.settings)
        assertEquals(listOf(listOf("a.jpg0", "c.jpg0")), draft.names)
        assertEquals(listOf(b), draft.leftOut)
        assertEquals(DuplicateKind.ALREADY_IMPORTED, draft.duplicates[b.uri.value])

        val restored = draft.restored(b, cards.settings)

        assertEquals(listOf(listOf("a.jpg0", "b.jpg0"), listOf("c.jpg0")), restored.names)
        assertTrue(restored.leftOut.isEmpty())
    }

    @Test
    fun `bringing a file back keeps the changes made by hand`() {
        val draft = draftOf(a, b, c).withCategory(cards)
        val edited = draft.edited { it.reorderDocuments(listOf(2, 1, 0)).removeDocument(1) }
        assertEquals(listOf(b), edited.leftOut)

        assertEquals(
            listOf(listOf("c.jpg0"), listOf("a.jpg0"), listOf("b.jpg0")),
            edited.restored(b, cards.settings).names,
        )
    }

    @Test
    fun `a removed file stays out of a new grouping`() {
        val edited = draftOf(a, b, c).withCategory(cards).edited { it.removeDocument(0) }

        val regrouped = edited.withGrouping(pairs, cards.settings)

        assertEquals(listOf(listOf("b.jpg0", "c.jpg0")), regrouped.names)
        assertFalse(regrouped.isEdited)
    }

    @Test
    fun `choosing the same category again keeps the preview`() {
        val edited = draftOf(a, b).withCategory(cards).edited { it.removeDocument(0) }.copy(isChoosingCategory = true)

        assertEquals(listOf(listOf("b.jpg0")), edited.withCategory(cards).names)
        assertFalse(edited.withCategory(books).isEdited)
    }

    @Test
    fun `a long pdf asks how to be split`() {
        val book = samplePdf("p.pdf", 3)
        val draft = draftOf(book).withCategory(cards)

        assertNull(draft.preview)
        assertEquals(GroupingError.PdfSplitRequired(listOf(book), 1..2), draft.groupingError(cards.settings))

        val split = draft.withGrouping(draft.grouping, cards.settings, pdfPagesPerDocument = 2)
        assertEquals(listOf(listOf("p.pdf0", "p.pdf1"), listOf("p.pdf2")), split.names)
        assertNull(split.groupingError(cards.settings))
    }

    @Test
    fun `a pdf with a removed page can be completed`() {
        val book = samplePdf("p.pdf", 3)
        val edited = draftOf(book).withCategory(books).edited { it.removePage(book.pages[1]) }
        assertEquals(listOf(book), edited.leftOut)

        assertEquals(listOf(listOf("p.pdf0", "p.pdf2"), listOf("p.pdf1")), edited.restored(book, books.settings).names)
    }

    @Test
    fun `the plan names the files left out`() {
        val failed = FailedFile(ImageUri("content://test/x"), "x.doc", ImportError.UNSUPPORTED_FORMAT)
        val draft = ImportDraft().withFiles(listOf(a, b), listOf(failed), setOf(b.sha256)).withCategory(cards)

        val plan = checkNotNull(draft.toPlan("batch"))

        assertEquals(cards.id, plan.categoryId)
        assertEquals(listOf(a), plan.files)
        assertEquals(listOf("b.jpg"), plan.ignoredFiles)
        assertEquals(listOf(failed), plan.failedFiles)
        assertNull(draft.edited { it.removeDocument(0) }.toPlan("batch"))
    }

    @Test
    fun `a draft survives being saved`() {
        val draft =
            draftOf(a, b, samplePdf("p.pdf", 2), known = setOf(b.sha256))
                .withCategory(cards)
                .withGrouping(pairs, cards.settings)
                .edited { it.removeDocument(0) }

        assertEquals(draft, ImportDraft.fromBytes(draft.toBytes()))
    }

    @Test
    fun `a very large batch fits in a saved state`() {
        val files = Array(1_000) { sampleImage("primary%3ADCIM%2FCamera%2Fscan $it.jpg").copy(sha256 = sha256Of(it)) }

        assertTrue(draftOf(*files).withCategory(cards).toBytes().size < 250_000)
    }

    private fun sha256Of(seed: Int): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(byteArrayOf(seed.toByte(), (seed shr 8).toByte()))
            .joinToString("") { "%02x".format(it) }
}
