package com.iscan.core.importer

import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import kotlinx.serialization.Serializable

/** How the files of a batch become documents. [groupFiles] explains what happens to PDF files. */
@Serializable
sealed interface Grouping {
    @Serializable
    data object OneFilePerDocument : Grouping

    @Serializable
    data class ImagesPerDocument(
        val count: Int,
    ) : Grouping

    @Serializable
    data object AllInOneDocument : Grouping

    companion object {
        /**
         * Returns the grouping to select first.
         *
         * With pages, everything goes in one document, unless the batch only has PDF files: each is then
         * a book of its own.
         */
        fun defaultFor(
            organization: Organization,
            files: List<ImportFile>,
        ): Grouping =
            when {
                organization == Organization.FACES -> OneFilePerDocument
                files.isNotEmpty() && files.all { it.format == ImportFormat.PDF } -> OneFilePerDocument
                else -> AllInOneDocument
            }
    }
}

/** Why files cannot be grouped as asked. */
sealed interface GroupingError {
    /** [allowed] is empty when the category has a single face. */
    data class ImagesPerDocumentOutOfRange(
        val allowed: IntRange,
    ) : GroupingError

    /** One document would have [count] faces. */
    data class FaceLimitExceeded(
        val limit: Int,
        val count: Int,
    ) : GroupingError

    /** Ask how many pages of these PDF files, too long for the category, go in each document. */
    data class PdfSplitRequired(
        val files: List<ImportFile>,
        val allowed: IntRange,
    ) : GroupingError

    data class PdfSplitOutOfRange(
        val allowed: IntRange,
    ) : GroupingError
}

/**
 * Groups [files], in the given order, into the documents of a category.
 *
 * PDF files, alone or mixed with images:
 * - [Grouping.OneFilePerDocument] and [Grouping.ImagesPerDocument]: a PDF is never mixed with other files.
 *   It gives one document, or several of [pdfPagesPerDocument] pages when it exceeds the face limit.
 * - [Grouping.ImagesPerDocument] only counts images. A PDF ends the group in progress, so that images on
 *   both sides of it never meet; that group is marked incomplete if images are missing.
 * - [Grouping.AllInOneDocument]: images and PDF pages follow each other in a single document.
 *
 * [pdfPagesPerDocument] is only used for the PDF files that exceed the face limit.
 *
 * Files in [leftOut] take their place in a group, then leave it: without them, every pair of front and back
 * that follows would mix two cards. Their group is marked incomplete, and disappears if nothing is left.
 */
fun groupFiles(
    files: List<ImportFile>,
    settings: CategorySettings,
    grouping: Grouping,
    pdfPagesPerDocument: Int? = null,
    leftOut: Set<ImageUri> = emptySet(),
): Outcome<ImportPreview, GroupingError> {
    val imported = files.filterNot { it.uri in leftOut }
    val maxFaces = settings.maxFaces.takeIf { settings.organization == Organization.FACES }
    val error =
        when (grouping) {
            Grouping.OneFilePerDocument -> {
                pdfSplitError(imported, maxFaces, pdfPagesPerDocument)
            }

            is Grouping.ImagesPerDocument -> {
                imageCountError(grouping.count, maxFaces) ?: pdfSplitError(imported, maxFaces, pdfPagesPerDocument)
            }

            Grouping.AllInOneDocument -> {
                faceLimitError(imported.sumOf { it.pageCount }, maxFaces)
            }
        }
    if (error != null) return Outcome.Failure(error)
    val groups =
        when (grouping) {
            Grouping.OneFilePerDocument -> {
                imported.flatMap { splitPages(it.pages, maxFaces, pdfPagesPerDocument) }
            }

            is Grouping.ImagesPerDocument -> {
                groupImages(files, grouping.count, leftOut) { splitPages(it.pages, maxFaces, pdfPagesPerDocument) }
            }

            Grouping.AllInOneDocument -> {
                listOf(groupOf(files, leftOut))
            }
        }
    return Outcome.Success(ImportPreview(emptyList(), maxFaces).plus(groups))
}

/** Pages of a future document. */
internal data class PageGroup(
    val pages: List<SourcePage>,
    val isIncomplete: Boolean = false,
    val missing: List<ImageUri> = emptyList(),
)

private fun groupOf(
    files: List<ImportFile>,
    leftOut: Set<ImageUri>,
    count: Int = files.size,
): PageGroup {
    val (missing, present) = files.partition { it.uri in leftOut }
    return PageGroup(
        pages = present.flatMap { it.pages },
        isIncomplete = missing.isNotEmpty() || files.size < count,
        missing = missing.map { it.uri },
    )
}

/** Cuts the pages of one file only when they exceed [maxFaces]. */
internal fun splitPages(
    pages: List<SourcePage>,
    maxFaces: Int?,
    pagesPerDocument: Int?,
): List<PageGroup> =
    if (maxFaces == null || pagesPerDocument == null || pages.size <= maxFaces) {
        listOf(PageGroup(pages))
    } else {
        pages.chunked(pagesPerDocument).map { PageGroup(it, isIncomplete = it.size < pagesPerDocument) }
    }

internal fun pdfSplitError(
    files: List<ImportFile>,
    maxFaces: Int?,
    pagesPerDocument: Int?,
): GroupingError? {
    val tooLong = files.filter { maxFaces != null && it.pageCount > maxFaces }
    if (maxFaces == null || tooLong.isEmpty()) return null
    val allowed = 1..maxFaces
    return when (pagesPerDocument) {
        null -> GroupingError.PdfSplitRequired(tooLong, allowed)
        !in allowed -> GroupingError.PdfSplitOutOfRange(allowed)
        else -> null
    }
}

internal fun faceLimitError(
    count: Int,
    maxFaces: Int?,
): GroupingError.FaceLimitExceeded? =
    if (maxFaces != null && count > maxFaces) GroupingError.FaceLimitExceeded(maxFaces, count) else null

private fun imageCountError(
    count: Int,
    maxFaces: Int?,
): GroupingError? {
    val allowed = ImportConfig.MIN_IMAGES_PER_DOCUMENT..(maxFaces ?: Int.MAX_VALUE)
    return if (count in allowed) null else GroupingError.ImagesPerDocumentOutOfRange(allowed)
}

private fun groupImages(
    files: List<ImportFile>,
    count: Int,
    leftOut: Set<ImageUri>,
    groupPdf: (ImportFile) -> List<PageGroup>,
): List<PageGroup> {
    val groups = mutableListOf<PageGroup>()
    var images = emptyList<ImportFile>()

    fun endGroup() {
        if (images.isNotEmpty()) groups += groupOf(images, leftOut, count)
        images = emptyList()
    }
    for (file in files) {
        if (file.format == ImportFormat.PDF) {
            endGroup()
            if (file.uri !in leftOut) groups += groupPdf(file)
        } else {
            images = images + file
            if (images.size == count) endGroup()
        }
    }
    endGroup()
    return groups
}
