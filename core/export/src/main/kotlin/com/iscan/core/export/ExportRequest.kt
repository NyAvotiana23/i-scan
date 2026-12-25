package com.iscan.core.export

import com.iscan.core.model.CustomField
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportContent
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT)
private val SCOPE_NAME = Regex("[a-z0-9-]+")
private const val LOT_DIGITS = 3

/**
 * @property prompt text written to `prompt-recherche.txt`.
 * @property customFields active custom fields. Others are left out of the export.
 * @property columns CSV columns, in order. `document_id` is added in front if it is missing.
 * @property documentsPerLot splits a ZIP export. Null for a single ZIP; ignored for CSV and TXT alone.
 * @property phoneRegion region used to read phone numbers without a country code, such as `FR`.
 */
data class ExportRequest(
    val content: ExportContent,
    val exportedAt: OffsetDateTime,
    val filters: ExportFilters,
    val prompt: String,
    val customFields: List<CustomField> = emptyList(),
    val columns: List<ExportColumn> = ExportColumn.defaults(customFields.map { it.id }),
    val documentsPerLot: Int? = null,
    val phoneRegion: String = "FR",
) {
    init {
        require(documentsPerLot == null || documentsPerLot > 0) { "A lot needs at least one document" }
    }

    internal val baseName get() = "export_${exportedAt.format(FILE_TIMESTAMP)}_${filters.scope}"

    internal fun isSplit(summary: ExportSummary) = content.isZip && lotCount(summary.documentCount, documentsPerLot) > 1

    /** @param lot number of the lot from 1, or null when the export is not split. */
    internal fun fileName(lot: Int?): String {
        val suffix = lot?.let { "_lot-${it.toString().padStart(LOT_DIGITS, '0')}" }.orEmpty()
        return "$baseName$suffix.${content.extension}"
    }
}

/**
 * How the documents were chosen, for `index.json`.
 *
 * @property scope end of the file name, such as `tout`, `flyers` or `selection`.
 * @property categories prefixes of the chosen categories. Empty means all of them.
 */
data class ExportFilters(
    val scope: String,
    val categories: List<String> = emptyList(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
) {
    init {
        require(SCOPE_NAME.matches(scope)) { "The scope is part of a file name" }
    }
}

/**
 * Totals the caller computes before the export, typically with one SQL query, so that the documents
 * are read only once.
 *
 * @property maxFaces highest face number among the documents organised in faces, 0 if there is none.
 * @property imageBytes total size of the image files.
 * @property textBytes total size of the OCR texts.
 */
data class ExportSummary(
    val documentCount: Int,
    val maxFaces: Int,
    val imageCount: Int,
    val imageBytes: Long,
    val textBytes: Long,
)

data class ExportProgress(
    val imagesDone: Int,
    val imageCount: Int,
)
