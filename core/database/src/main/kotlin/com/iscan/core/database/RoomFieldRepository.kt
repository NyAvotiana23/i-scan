package com.iscan.core.database

import androidx.room3.withReadTransaction
import com.iscan.core.extraction.CustomFieldResult
import com.iscan.core.extraction.compileCustomField
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldRepository
import com.iscan.core.model.OcrQueue
import com.iscan.core.model.Outcome
import com.iscan.core.model.ReapplyProgress
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Used for a name without any Latin letter or digit. */
private const val FALLBACK_KEY = "champ"

/** Identifier that no saved field has. */
private const val NEW_FIELD = 0L

internal class RoomFieldRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val rules: RulesProvider,
        private val queue: OcrQueue,
    ) : FieldRepository {
        private val fields = database.fields()

        override fun observeCustomFields(): Flow<List<CustomField>> =
            fields.observeAll().map { all -> all.map { it.toModel() } }.distinctUntilChanged()

        override fun observeDisabledFields(categoryId: Long): Flow<Set<FieldRef>> =
            fields.observeDisabled(categoryId).map { all -> all.map(::fieldRefOf).toSet() }.distinctUntilChanged()

        override suspend fun setEnabled(
            categoryId: Long,
            field: FieldRef,
            isEnabled: Boolean,
        ): Outcome<Unit, StorageError> =
            write {
                if (isEnabled) {
                    fields.enable(categoryId, field.storageKey())
                } else {
                    fields.disable(DisabledFieldEntity(categoryId, field.storageKey()))
                }
                // Only for the search: the screens filter the values when they show them.
                database.followUp().markCategory(categoryId)
            }.also { if (it is Outcome.Success) queue.start() }

        override suspend fun create(
            name: String,
            definition: CustomFieldDefinition,
        ): Outcome<Long, CustomFieldError> =
            database.writeSafely(CustomFieldError::Storage) { database.createCustomField(name, definition) }

        override suspend fun update(
            id: Long,
            name: String,
            definition: CustomFieldDefinition,
        ): Outcome<Unit, CustomFieldError> =
            database.writeSafely(CustomFieldError::Storage) {
                val all = fields.all()
                val error =
                    if (all.none { it.id == id }) CustomFieldError.NotFound else findProblem(id, name, definition, all)
                if (error != null) return@writeSafely Outcome.Failure(error)
                fields.update(newField(name, definition, all.filter { it.id != id }).copy(id = id))
                Outcome.Success(Unit)
            }

        override suspend fun delete(id: Long): Outcome<Unit, StorageError> =
            write {
                val name = fields.all().firstOrNull { it.id == id }?.name ?: return@write
                val field = FieldRef.Custom(id).storageKey()
                val corrected = database.corrections().ofField(field)
                corrected.forEach {
                    if (it.state.isRemoved) {
                        database.corrections().delete(it.id)
                    } else {
                        val free = FieldRef.Free(name).storageKey()
                        database.corrections().save(it.copy(state = it.state.copy(field = free)))
                    }
                    database.history().clear(it.state.documentId)
                }
                database.history().clearField(field)
                database.followUp().markField(field)
                database.readingWriter().deleteField(field)
                fields.forget(field)
                fields.delete(id)
                val current = rules.current()
                corrected.map { it.state.documentId }.distinct().forEach { database.refresh(it, current) }
            }.also { if (it is Outcome.Success) queue.start() }

        override suspend fun preview(
            documentId: Long,
            definition: CustomFieldDefinition,
        ): Outcome<List<String>, CustomFieldError> =
            when (val compiled = compileCustomField(definition)) {
                is CustomFieldResult.Invalid -> {
                    Outcome.Failure(compiled.error)
                }

                is CustomFieldResult.Valid -> {
                    val content = database.withReadTransaction { database.loadContent(documentId) }
                    Outcome.Success(
                        content
                            ?.texts()
                            .orEmpty()
                            .flatMap(compiled.rule::extract)
                            .distinct(),
                    )
                }
            }

        override suspend fun reapplyToDocuments(): Outcome<Unit, StorageError> =
            write { database.followUp().markAll() }.also { if (it is Outcome.Success) queue.start() }

        override fun observeReapply(): Flow<ReapplyProgress?> =
            combine(database.followUp().observeRemaining(), database.followUp().observeTotal()) { remaining, total ->
                if (remaining == 0) null else ReapplyProgress((total - remaining).coerceAtLeast(0), total)
            }.distinctUntilChanged()

        private suspend fun write(change: suspend () -> Unit): Outcome<Unit, StorageError> =
            database.writeSafely({ it }) { Outcome.Success(change()) }
    }

/** Creates a personal field, or refuses it. Call it inside a transaction. */
internal suspend fun IScanDatabase.createCustomField(
    name: String,
    definition: CustomFieldDefinition,
): Outcome<Long, CustomFieldError> {
    val all = fields().all()
    findProblem(NEW_FIELD, name, definition, all)?.let { return Outcome.Failure(it) }
    return Outcome.Success(fields().insert(newField(name, definition, all)))
}

private fun findProblem(
    id: Long,
    name: String,
    definition: CustomFieldDefinition,
    all: List<CustomFieldEntity>,
): CustomFieldError? {
    val comparable = CategoryRules.comparableName(name)
    return when {
        name.isBlank() -> CustomFieldError.NameBlank
        all.any { it.id != id && it.comparableName == comparable } -> CustomFieldError.NameTaken
        else -> (compileCustomField(definition) as? CustomFieldResult.Invalid)?.error
    }
}

private fun newField(
    name: String,
    definition: CustomFieldDefinition,
    others: List<CustomFieldEntity>,
): CustomFieldEntity {
    val base = CategoryRules.identifiersFor(name).prefix.ifEmpty { FALLBACK_KEY }
    val taken = others.map { it.exportKey }.toSet()
    val key = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { it !in taken }
    return CustomFieldEntity(
        name = name.trim(),
        comparableName = CategoryRules.comparableName(name),
        exportKey = key,
        kind = definition.kind,
        definition = definition.toStorage(),
    )
}
