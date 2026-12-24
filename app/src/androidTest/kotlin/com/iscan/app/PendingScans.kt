package com.iscan.app

import com.iscan.core.model.BatchChange
import com.iscan.core.model.BatchId
import com.iscan.core.model.BatchImage
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ScanRecovery
import com.iscan.core.model.ScanResult

private const val MISSING_ID = 999L

/** Leaves two scans on the phone whose document and category are gone, then resumes them as at startup. */
suspend fun ScanRecovery.leaveTwoPending(
    store: ImageStore,
    scan: ScanResult,
) {
    val images = (scan as ScanResult.Scanned).images
    listOf(BatchChange.AddParts(MISSING_ID), BatchChange.NewDocument(MISSING_ID, "Europe/Paris"))
        .forEachIndexed { index, change ->
            val batchImages = images.map { BatchImage(it.value, "${BatchId.random().value}.jpg") }
            store.prepare(ImageBatch(BatchId.random(), index + 1L, change, DocumentSource.SCAN, batchImages))
        }
    resumeAtStartup()
}
