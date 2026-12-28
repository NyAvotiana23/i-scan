package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/** Tags, and the documents that have them. */
interface TagRepository {
    /** Emits every tag, by name. */
    fun observeAll(): Flow<List<Tag>>

    /** Emits the tags of each document. A document without any is missing. */
    fun observeAssignments(): Flow<Map<Long, Set<Long>>>

    suspend fun create(
        name: String,
        parentId: Long? = null,
    ): Outcome<Long, TagError>

    /** Renames a tag or moves it under another one, with everything it holds. */
    suspend fun update(tag: Tag): Outcome<Unit, TagError>

    /** Deletes a tag. Its documents stay, and its children go up to its parent. */
    suspend fun delete(id: Long): Outcome<Unit, TagError>

    /** Gives a tag to documents, or takes it away from them. */
    suspend fun assign(
        documentIds: Set<Long>,
        tagId: Long,
        isAssigned: Boolean,
    ): Outcome<Unit, TagError>
}
