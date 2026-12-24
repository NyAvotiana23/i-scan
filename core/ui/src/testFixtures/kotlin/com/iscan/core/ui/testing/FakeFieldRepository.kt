package com.iscan.core.ui.testing

import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.Outcome
import com.iscan.core.model.ReapplyProgress
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Keeps fields in memory. Refuses what [refusal] says, and otherwise accepts everything. */
class FakeFieldRepository(
    vararg fields: CustomField,
) : FieldRepository {
    val all = MutableStateFlow(fields.toList())
    val disabled = MutableStateFlow<Map<Long, Set<FieldRef>>>(emptyMap())
    val progress = MutableStateFlow<ReapplyProgress?>(null)
    var refusal: CustomFieldError? = null
    var storageRefusal: StorageError? = null
    var reapplyCount = 0

    override fun observeCustomFields(): Flow<List<CustomField>> = all

    override fun observeDisabledFields(categoryId: Long): Flow<Set<FieldRef>> =
        disabled.map { it[categoryId].orEmpty() }

    override suspend fun setEnabled(
        categoryId: Long,
        field: FieldRef,
        isEnabled: Boolean,
    ): Outcome<Unit, StorageError> =
        store {
            disabled.update {
                val current = it[categoryId].orEmpty()
                it + (categoryId to if (isEnabled) current - field else current + field)
            }
        }

    override suspend fun create(
        name: String,
        definition: CustomFieldDefinition,
    ): Outcome<Long, CustomFieldError> {
        refusal?.let { return Outcome.Failure(it) }
        val id = all.value.size + 1L
        all.update { it + CustomField(id, name, name.lowercase(), definition) }
        return Outcome.Success(id)
    }

    override suspend fun update(
        id: Long,
        name: String,
        definition: CustomFieldDefinition,
    ): Outcome<Unit, CustomFieldError> {
        refusal?.let { return Outcome.Failure(it) }
        all.update { list -> list.map { if (it.id == id) it.copy(name = name, definition = definition) else it } }
        return Outcome.Success(Unit)
    }

    override suspend fun delete(id: Long): Outcome<Unit, StorageError> =
        store { all.update { list -> list.filterNot { it.id == id } } }

    /** Finds the keywords themselves, or the pattern. */
    override suspend fun preview(
        documentId: Long,
        definition: CustomFieldDefinition,
    ): Outcome<List<String>, CustomFieldError> {
        refusal?.let { return Outcome.Failure(it) }
        return Outcome.Success(
            when (definition) {
                is CustomFieldDefinition.Keywords -> definition.keywords
                is CustomFieldDefinition.Expression -> listOf(definition.pattern)
            },
        )
    }

    override suspend fun reapplyToDocuments(): Outcome<Unit, StorageError> = store { reapplyCount++ }

    override fun observeReapply(): Flow<ReapplyProgress?> = progress

    private fun store(change: () -> Unit): Outcome<Unit, StorageError> {
        storageRefusal?.let { return Outcome.Failure(it) }
        change()
        return Outcome.Success(Unit)
    }
}
