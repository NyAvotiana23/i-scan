package com.iscan.core.export

import com.iscan.core.model.ExportContent

// ponytail: rough averages, good enough to warn about a large export. Measure real exports to refine them.
private const val ROW_BYTES = 250L
private const val METADATA_BYTES = 1_500L
private const val TEXT_COPIES_IN_ZIP = 2L

/** Approximate size of the whole export, all lots included, in bytes. */
fun ExportSummary.estimateSize(content: ExportContent): Long {
    val report = imageCount * ROW_BYTES + textBytes
    val metadata = imageCount * METADATA_BYTES + textBytes * TEXT_COPIES_IN_ZIP
    return when (content) {
        ExportContent.CSV, ExportContent.TXT -> report
        ExportContent.ZIP_WITHOUT_IMAGES -> metadata
        ExportContent.FULL_ZIP -> metadata + imageBytes
    }
}

/** Number of ZIP files produced for [documentCount] documents. */
fun lotCount(
    documentCount: Int,
    documentsPerLot: Int?,
): Int = if (documentsPerLot == null) 1 else (documentCount + documentsPerLot - 1) / documentsPerLot
