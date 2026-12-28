package com.iscan.core.database

import com.iscan.core.model.CategoryRules
import com.iscan.core.model.Outcome
import com.iscan.core.model.Tag
import com.iscan.core.model.TagError
import com.iscan.core.model.TagRepository
import com.iscan.core.model.withDescendants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Identifier that no saved tag has. */
private const val NEW_TAG = 0L

internal class RoomTagRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
    ) : TagRepository {
        private val tags = database.tags()

        override fun observeAll(): Flow<List<Tag>> =
            tags.observeAll().map { rows -> rows.map { it.toModel() } }.distinctUntilChanged()

        override fun observeAssignments(): Flow<Map<Long, Set<Long>>> =
            tags
                .observeAssignments()
                .map { rows -> rows.groupBy({ it.documentId }, { it.tagId }).mapValues { it.value.toSet() } }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)

        override suspend fun create(
            name: String,
            parentId: Long?,
        ): Outcome<Long, TagError> =
            database.writeSafely(TagError::Storage) {
                val tag = Tag(NEW_TAG, name, parentId)
                problemOf(tag)?.let { Outcome.Failure(it) } ?: Outcome.Success(tags.insert(tag.toEntity()))
            }

        override suspend fun update(tag: Tag): Outcome<Unit, TagError> =
            database.writeSafely(TagError::Storage) {
                val problem = if (tags.all().none { it.id == tag.id }) TagError.NotFound else problemOf(tag)
                problem?.let { Outcome.Failure(it) } ?: Outcome.Success(tags.update(tag.toEntity()))
            }

        override suspend fun delete(id: Long): Outcome<Unit, TagError> =
            database.writeSafely(TagError::Storage) {
                val tag = tags.all().find { it.id == id } ?: return@writeSafely Outcome.Failure(TagError.NotFound)
                tags.moveChildren(id, tag.parentId)
                tags.delete(id)
                Outcome.Success(Unit)
            }

        override suspend fun assign(
            documentIds: Set<Long>,
            tagId: Long,
            isAssigned: Boolean,
        ): Outcome<Unit, TagError> =
            database.writeSafely(TagError::Storage) {
                val present = database.documents().find(documentIds).map { it.id }
                when {
                    !isAssigned -> {
                        tags.unassign(tagId, present)
                        Outcome.Success(Unit)
                    }

                    tags.all().none { it.id == tagId } || present.size < documentIds.size -> {
                        Outcome.Failure(TagError.NotFound)
                    }

                    else -> {
                        tags.assign(present.map { DocumentTagEntity(it, tagId) })
                        Outcome.Success(Unit)
                    }
                }
            }

        private suspend fun problemOf(tag: Tag): TagError? {
            val all = tags.all().map { it.toModel() }
            val name = CategoryRules.comparableName(tag.name)
            return when {
                tag.name.isBlank() -> TagError.NameBlank

                all.any { it.id != tag.id && CategoryRules.comparableName(it.name) == name } -> TagError.NameTaken

                tag.parentId == null -> null

                all.none { it.id == tag.parentId } -> TagError.ParentInvalid

                // Otherwise the tag would hold itself, and no longer be anywhere in the tree.
                tag.id != NEW_TAG && tag.parentId in all.withDescendants(tag.id) -> TagError.ParentInvalid

                else -> null
            }
        }
    }
