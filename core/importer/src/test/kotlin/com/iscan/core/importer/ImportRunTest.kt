package com.iscan.core.importer

import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportResult
import com.iscan.core.model.ImportState
import com.iscan.core.model.StoredImport
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportRunTest {
    private val images = List(6) { sampleImage("$it.jpg") }
    private val plan =
        groupFiles(images, faces(), Grouping.ImagesPerDocument(2))
            .value()
            .toPlan("batch", categoryId = 7, ignoredFiles = listOf("old.jpg"))

    private fun run(
        progress: DocumentProgress?,
        vararg results: ImportResult,
    ) = plan.toRun(
        StoredImport("batch", ImportState.RUNNING, plan.toJson(), results.toList()),
        progress,
        isResumed = true,
    )

    @Test
    fun `images of a document in progress are only counted once`() {
        val created = ImportResult("batch-0", failure = null)

        assertEquals(0, run(progress = null).doneImages)
        assertEquals(3, run(DocumentProgress("batch-1", 1), created).doneImages)
        assertEquals(2, run(DocumentProgress("batch-0", 1), created).doneImages)
        assertEquals(6, run(progress = null).totalImages)
    }

    @Test
    fun `the report names every file of a document that failed`() {
        val failure = ImportFailure(ImportError.UNREADABLE.name, images[3].uri.value)

        val report = run(null, ImportResult("batch-0", null), ImportResult("batch-1", failure)).report

        assertEquals(1, report.importedDocuments)
        assertEquals(listOf("old.jpg"), report.ignoredFiles)
        assertEquals(
            listOf("2.jpg" to ImportError.DOCUMENT_INCOMPLETE, "3.jpg" to ImportError.UNREADABLE),
            report.failedFiles.map { it.name to it.error },
        )
    }
}
