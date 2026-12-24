package com.iscan.core.importer

import com.iscan.core.model.ImageUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.OffsetDateTime

class ImportPlanTest {
    private val a = sampleImage("a.jpg").copy(originalDate = OffsetDateTime.parse("2026-12-05T14:32:10+01:00"))
    private val book = samplePdf("p.pdf", 3)
    private val failed = FailedFile(ImageUri("content://test/x"), "x.pdf", ImportError.PDF_PROTECTED)
    private val plan =
        groupFiles(listOf(a, book), faces(), Grouping.OneFilePerDocument, pdfPagesPerDocument = 2)
            .value()
            .toPlan("batch", categoryId = 7, ignoredFiles = listOf("old.jpg"), failedFiles = listOf(failed))

    @Test
    fun `a plan lists each file once and its documents in order`() {
        assertEquals(listOf(a, book), plan.files)
        assertEquals(
            listOf(
                PlannedDocument("batch-0", listOf(PlannedPage(0, 0))),
                PlannedDocument("batch-1", listOf(PlannedPage(1, 0), PlannedPage(1, 1))),
                PlannedDocument("batch-2", listOf(PlannedPage(1, 2))),
            ),
            plan.documents,
        )
    }

    @Test
    fun `a plan survives being saved`() {
        assertEquals(plan, ImportPlan.fromJson(plan.toJson()))
    }

    @Test
    fun `an interrupted import goes on without repeating a document`() {
        val saved = mutableSetOf<String>()
        saved += plan.remaining(saved).first().key

        val reloaded = ImportPlan.fromJson(plan.toJson())

        assertEquals(listOf("batch-1", "batch-2"), reloaded.remaining(saved).map { it.key })
        assertEquals(emptyList<PlannedDocument>(), reloaded.remaining(plan.documents.map { it.key }.toSet()))
    }

    @Test
    fun `a broken or newer plan is refused`() {
        val newer = plan.toJson().replace("\"version\":1", "\"version\":2")
        for (json in listOf("", "{}", plan.toJson().dropLast(5), newer)) {
            assertThrows(IllegalArgumentException::class.java) { ImportPlan.fromJson(json) }
        }
        assertThrows(IllegalArgumentException::class.java) { plan.copy(files = listOf(a)) }
    }

    @Test
    fun `every file of a failed document is reported`() {
        val b = sampleImage("b.jpg")
        val pair = groupFiles(listOf(a, b), faces(), Grouping.AllInOneDocument).value().toPlan("pair", categoryId = 7)

        val failures = pair.failuresOf(pair.documents.single(), b.uri, ImportError.UNREADABLE)

        assertEquals(
            listOf("a.jpg" to ImportError.DOCUMENT_INCOMPLETE, "b.jpg" to ImportError.UNREADABLE),
            failures.map { it.name to it.error },
        )
    }
}
