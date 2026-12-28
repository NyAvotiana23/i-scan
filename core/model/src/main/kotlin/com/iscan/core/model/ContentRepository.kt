package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/** A line chosen on an image or in the list, see [TextLine]. */
data class LineRef(
    val imageId: Long,
    val block: Int,
    val line: Int,
)

/** Something the user corrected, which can be cancelled on its own. */
sealed interface CorrectedElement {
    data class Value(
        val id: ValueId.Corrected,
    ) : CorrectedElement

    data class Text(
        val imageId: Long,
    ) : CorrectedElement

    data object Label : CorrectedElement

    /** Everything changed at once by one call. */
    data class Action(
        val id: String,
    ) : CorrectedElement
}

/** Gives what [ContentRepository.undo] can cancel, or null when there was nothing to change. */
typealias CorrectionOutcome = Outcome<CorrectedElement.Action?, CorrectionError>

/**
 * What was read on the documents, with the corrections of the user. [ValueRepository] changes the values.
 *
 * The result of the recognition is never overwritten: a correction is saved beside it.
 */
interface ContentRepository {
    /** Emits the content of a document, corrections applied, then null once the document no longer exists. */
    fun observe(documentId: Long): Flow<DocumentContent?>

    /** Emits the lines read on an image with their positions; empty until recognition has run. */
    fun observeLines(imageId: Long): Flow<List<TextLine>>

    /**
     * Replaces the text of an image; an empty text is allowed. Automatic values are then searched in the new text.
     * A face or page usually has one image; when it has several, each keeps its own text.
     */
    suspend fun correctText(
        imageId: Long,
        text: String,
    ): CorrectionOutcome

    /** Goes back to the text read by the engine. */
    suspend fun restoreText(imageId: Long): CorrectionOutcome

    /** Removes the « à vérifier » mark of a corrected text. */
    suspend fun confirmText(imageId: Long): CorrectionOutcome

    /** Changes the label of a document in pages; null goes back to the first readable line. */
    suspend fun setLabel(
        documentId: Long,
        label: String?,
    ): CorrectionOutcome

    /**
     * « Annuler »: cancels the last correction of a document, or the last one of [element].
     * The history of a document is cleared when a face is scanned again or deleted, or the category changes.
     *
     * @return whether there was something to cancel.
     */
    suspend fun undo(
        documentId: Long,
        element: CorrectedElement? = null,
    ): Outcome<Boolean, CorrectionError>

    /** Reads the images again. Corrections stay. */
    suspend fun rerunOcr(imageIds: Set<Long>): Outcome<Unit, CorrectionError>
}

/**
 * Values of the documents, as corrected by the user.
 *
 * Neither a new recognition, nor new rules, nor a face scanned again can replace a manual value or bring back a
 * removed one.
 */
interface ValueRepository {
    /**
     * Adds a manual value. In faces, [FieldRef.Company] replaces the single company of the document.
     *
     * @param partId face or page shown to the user. In pages, it receives the value (the first page when null).
     */
    suspend fun addValue(
        documentId: Long,
        partId: Long?,
        field: FieldRef,
        value: String,
    ): CorrectionOutcome

    /** Replaces a value, automatic or manual. */
    suspend fun changeValue(
        documentId: Long,
        id: ValueId,
        value: String,
    ): CorrectionOutcome

    /** Removes a value. It does not come back by itself, but can be restored from [FieldSheet.removed]. */
    suspend fun removeValue(
        documentId: Long,
        id: ValueId,
    ): CorrectionOutcome

    /** « Rétablir »: drops a correction and shows the automatic value again; brings back a removed manual value. */
    suspend fun restoreValue(
        documentId: Long,
        id: ValueId.Corrected,
    ): CorrectionOutcome

    /** « Confirmer »: keeps the value as it is, makes it manual and removes its « à vérifier » mark. */
    suspend fun confirmValue(
        documentId: Long,
        id: ValueId,
    ): CorrectionOutcome

    /**
     * « Utiliser comme… »: saves the chosen lines, joined in reading order, as a value of [field].
     * When they hold exactly one value of that field, only that value is kept: `Tél : 01 23 45 67 89` gives the number.
     */
    suspend fun useLines(
        documentId: Long,
        lines: Set<LineRef>,
        field: FieldRef,
    ): CorrectionOutcome

    /**
     * Renames a free field, given by one of its values, which becomes [value]. Every value of the field on the same
     * page follows, and « Annuler » cancels all of it at once.
     */
    suspend fun renameFreeField(
        documentId: Long,
        id: ValueId.Corrected,
        name: String,
        value: String,
    ): CorrectionOutcome

    /** Creates a personal field from the free field [name]; its values in this document move to the new field. */
    suspend fun convertFreeField(
        documentId: Long,
        name: String,
        definition: CustomFieldDefinition = CustomFieldDefinition.Keywords(listOf(name)),
    ): Outcome<Long, CustomFieldError>

    /** Tells whether the format of a value being typed looks wrong. Only a warning: saving stays possible. */
    suspend fun isDoubtful(
        field: FieldRef,
        value: String,
    ): Boolean
}

/** Text being typed, kept if the application is closed before it is saved. */
interface DraftRepository {
    /** Returns the drafts of a document, by the key given to [save]. */
    suspend fun load(documentId: Long): Map<String, String>

    /** Saves a draft, or deletes it when [text] is null. [key] names the edited element and belongs to the screen. */
    suspend fun save(
        documentId: Long,
        key: String,
        text: String?,
    ): Outcome<Unit, StorageError>
}

/** Where to search. The constant names are saved: never rename one. */
enum class SearchScope {
    /** Also what no other scope holds, such as the number of the document or a SIRET. */
    EVERYTHING,

    COMPANY,

    /** Phone numbers and e-mail addresses. */
    CONTACT,

    /** What is written on the images, corrections included, and in the codes. */
    TEXT,
}

interface SearchRepository {
    /**
     * Emits the documents that contain every word of [query], newest first, corrections included.
     * Case and accents are ignored, and the end of a word can be missing. A blank query gives every document.
     */
    fun search(
        query: String,
        categoryId: Long? = null,
        scope: SearchScope = SearchScope.EVERYTHING,
    ): Flow<List<DocumentSummary>>
}
