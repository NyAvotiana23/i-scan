package com.iscan.core.ui.testing

import com.iscan.core.model.Outcome
import com.iscan.core.model.Tag
import com.iscan.core.model.TagError
import com.iscan.core.model.TagRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Keeps tags in memory. Refuses what [refusal] says, and otherwise accepts everything. */
class FakeTagRepository(
    vararg tags: Tag,
    assignments: Map<Long, Set<Long>> = emptyMap(),
) : TagRepository {
    val all = MutableStateFlow(tags.toList())
    val assigned = MutableStateFlow(assignments)
    var refusal: TagError? = null

    override fun observeAll(): Flow<List<Tag>> = all

    override fun observeAssignments(): Flow<Map<Long, Set<Long>>> = assigned

    override suspend fun create(
        name: String,
        parentId: Long?,
    ): Outcome<Long, TagError> =
        unlessRefused {
            val id = all.value.size + 1L
            all.update { it + Tag(id, name, parentId) }
            id
        }

    override suspend fun update(tag: Tag): Outcome<Unit, TagError> =
        unlessRefused { all.update { list -> list.map { if (it.id == tag.id) tag else it } } }

    override suspend fun delete(id: Long): Outcome<Unit, TagError> =
        unlessRefused { all.update { list -> list.filterNot { it.id == id } } }

    override suspend fun assign(
        documentIds: Set<Long>,
        tagId: Long,
        isAssigned: Boolean,
    ): Outcome<Unit, TagError> =
        unlessRefused {
            assigned.update { current ->
                current +
                    documentIds.associateWith { id ->
                        val own = current[id].orEmpty()
                        if (isAssigned) own + tagId else own - tagId
                    }
            }
        }

    private fun <T> unlessRefused(action: () -> T): Outcome<T, TagError> =
        refusal?.let { Outcome.Failure(it) } ?: Outcome.Success(action())
}
