package com.iscan.core.importer

import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import kotlinx.serialization.Serializable

/** A document of the preview: one face or page per element of [pages]. */
@Serializable
data class DocumentDraft(
    /** Stays the same through every change and is never given again in the same preview. */
    val id: Int,
    val pages: List<SourcePage>,
    /** Fewer images than the grouping asked for, or a file left out. Splitting, merging or removing pages clears it. */
    val isIncomplete: Boolean,
    /** Files left out of this document. [ImportPreview.restore] puts them back in it. */
    val missing: List<
        @Serializable(with = ImageUriSerializer::class)
        ImageUri,
    > = emptyList(),
)

/**
 * What an import will create, before anything is copied. Every change returns a new preview.
 *
 * A change that no longer makes sense, for example on a document removed by a first tap, returns the same
 * preview. A document never becomes empty: it disappears with its last page.
 */
@Serializable
data class ImportPreview(
    val documents: List<DocumentDraft>,
    /** Null when the category has no limit. */
    val maxFaces: Int?,
    private val nextId: Int = 0,
) {
    /** Gives the documents a new order; [ids] must list them all. */
    fun reorderDocuments(ids: List<Int>): ImportPreview {
        val byId = documents.associateBy { it.id }
        return if (ids.size == byId.size &&
            ids.toSet() == byId.keys
        ) {
            copy(documents = ids.map(byId::getValue))
        } else {
            this
        }
    }

    /** Gives the pages of a document a new order; [pages] must list them all. */
    fun reorderPages(
        id: Int,
        pages: List<SourcePage>,
    ): ImportPreview =
        copy(
            documents =
                documents.map {
                    val isSameContent = it.pages.size == pages.size && it.pages.toSet() == pages.toSet()
                    if (it.id == id && isSameContent) it.copy(pages = pages) else it
                },
        )

    /** Cuts a document in two; the page at [atIndex] becomes the first of the new one. */
    fun split(
        id: Int,
        atIndex: Int,
    ): ImportPreview {
        val index = documents.indexOfFirst { it.id == id }
        val pages = documents.getOrNull(index)?.pages.orEmpty()
        if (atIndex !in 1..<pages.size) return this
        val halves =
            listOf(
                DocumentDraft(id, pages.take(atIndex), isIncomplete = false),
                DocumentDraft(nextId, pages.drop(atIndex), isIncomplete = false),
            )
        return copy(
            documents = documents.take(index) + halves + documents.drop(index + 1),
            nextId = nextId + 1,
        )
    }

    /** Joins documents, in the order of the list, in place of the first one. */
    fun merge(ids: Set<Int>): Outcome<ImportPreview, GroupingError.FaceLimitExceeded> {
        val joined = documents.filter { it.id in ids }
        if (joined.size < 2) return Outcome.Success(this)
        val merged =
            DocumentDraft(
                id = joined.first().id,
                pages = joined.flatMap { it.pages },
                isIncomplete = false,
                missing = joined.flatMap { it.missing },
            )
        val error = faceLimitError(merged.pages.size, maxFaces)
        return if (error != null) {
            Outcome.Failure(error)
        } else {
            val others = joined.drop(1).toSet()
            Outcome.Success(copy(documents = (documents - others).map { if (it.id == merged.id) merged else it }))
        }
    }

    fun removeDocument(id: Int): ImportPreview = copy(documents = documents.filterNot { it.id == id })

    fun removePage(page: SourcePage): ImportPreview =
        editDocumentOf(page) { it.copy(pages = it.pages - page, isIncomplete = false) }

    /**
     * Adds the pages of [file] that are not in the preview: in the document that it was left out of, if there
     * is still room, else as new documents at the end.
     *
     * This brings back a duplicate or something removed. As in [groupFiles], pages that exceed the face
     * limit need [pdfPagesPerDocument].
     */
    fun restore(
        file: ImportFile,
        pdfPagesPerDocument: Int? = null,
    ): Outcome<ImportPreview, GroupingError> {
        val present = documents.flatMapTo(mutableSetOf()) { it.pages }
        val missing = file.pages.filterNot { it in present }
        val home = documents.find { file.uri in it.missing }
        if (home != null && faceLimitError(home.pages.size + missing.size, maxFaces) == null) {
            return Outcome.Success(copy(documents = documents.map { if (it === home) it.with(file, missing) else it }))
        }
        val error = pdfSplitError(listOf(file.copy(pageCount = missing.size)), maxFaces, pdfPagesPerDocument)
        return when {
            error is GroupingError.PdfSplitRequired -> Outcome.Failure(error.copy(files = listOf(file)))
            error != null -> Outcome.Failure(error)
            else -> Outcome.Success(plus(splitPages(missing, maxFaces, pdfPagesPerDocument)))
        }
    }

    internal fun plus(groups: List<PageGroup>): ImportPreview {
        val added =
            groups
                .filter { it.pages.isNotEmpty() }
                .mapIndexed { index, group ->
                    DocumentDraft(nextId + index, group.pages, group.isIncomplete, group.missing)
                }
        return copy(documents = documents + added, nextId = nextId + added.size)
    }

    private fun editDocumentOf(
        page: SourcePage,
        change: (DocumentDraft) -> DocumentDraft,
    ): ImportPreview =
        copy(
            documents =
                documents
                    .map { if (page in it.pages) change(it) else it }
                    .filter { it.pages.isNotEmpty() },
        )
}

/** Puts [file] back at the place that its name gives it. */
private fun DocumentDraft.with(
    file: ImportFile,
    added: List<SourcePage>,
): DocumentDraft {
    val name = NaturalName(file.name)
    val index = pages.indexOfFirst { NaturalName(it.file.name) > name }.let { if (it < 0) pages.size else it }
    val stillMissing = missing - file.uri
    return copy(
        pages = pages.take(index) + added + pages.drop(index),
        isIncomplete = isIncomplete && stillMissing.isNotEmpty(),
        missing = stillMissing,
    )
}
