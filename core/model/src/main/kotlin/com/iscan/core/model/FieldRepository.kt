package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/** Reading again the saved text of every document with the current rules. */
data class ReapplyProgress(
    val done: Int,
    /** Images whose text has been read. */
    val total: Int,
)

/** Fields of the user, and fields used by each category. */
interface FieldRepository {
    /** Emits the personal fields, sorted by name. */
    fun observeCustomFields(): Flow<List<CustomField>>

    /** Emits the fields turned off for a category. Every other field, new ones included, is on. */
    fun observeDisabledFields(categoryId: Long): Flow<Set<FieldRef>>

    /**
     * Turns a built-in or personal field on or off for a category. The effect is immediate, without
     * [reapplyToDocuments]. Values typed by the user stay visible in a field that is off.
     */
    suspend fun setEnabled(
        categoryId: Long,
        field: FieldRef,
        isEnabled: Boolean,
    ): Outcome<Unit, StorageError>

    /** Creates a field, on in every category. Existing documents wait for [reapplyToDocuments]. */
    suspend fun create(
        name: String,
        definition: CustomFieldDefinition,
    ): Outcome<Long, CustomFieldError>

    /** Changes a field. Existing documents keep their values until [reapplyToDocuments]. */
    suspend fun update(
        id: Long,
        name: String,
        definition: CustomFieldDefinition,
    ): Outcome<Unit, CustomFieldError>

    /** Deletes a field and what its rule found. Values typed by the user become free fields of their document. */
    suspend fun delete(id: Long): Outcome<Unit, StorageError>

    /** Shows what [definition] finds in a document, without saving anything. Meant to be called while typing. */
    suspend fun preview(
        documentId: Long,
        definition: CustomFieldDefinition,
    ): Outcome<List<String>, CustomFieldError>

    /**
     * Applies the current rules to the text already read, without a new recognition.
     * Runs in the background, resumes after an interruption and never changes what the user corrected.
     */
    suspend fun reapplyToDocuments(): Outcome<Unit, StorageError>

    /** Emits the progress of [reapplyToDocuments], or null when it is not running. */
    fun observeReapply(): Flow<ReapplyProgress?>
}
