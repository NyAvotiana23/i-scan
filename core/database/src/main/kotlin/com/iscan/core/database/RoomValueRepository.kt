package com.iscan.core.database

import com.iscan.core.extraction.CustomFieldResult
import com.iscan.core.extraction.compileCustomField
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.LineRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueRepository
import javax.inject.Inject

internal class RoomValueRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val rules: RulesProvider,
    ) : ValueRepository {
        private val log = CorrectionLog(database.corrections(), database.history())

        override suspend fun addValue(
            documentId: Long,
            partId: Long?,
            field: FieldRef,
            value: String,
        ): Outcome<Unit, CorrectionError> =
            invalid(field, value)?.let { Outcome.Failure(it) }
                ?: edit(documentId) { _, _ -> add(partId, field.trimmed(), value) }

        override suspend fun changeValue(
            documentId: Long,
            id: ValueId,
            value: String,
        ): Outcome<Unit, CorrectionError> =
            if (value.isBlank()) {
                Outcome.Failure(CorrectionError.EmptyValue)
            } else {
                edit(documentId) { _, _ -> change(id, value) }
            }

        override suspend fun removeValue(
            documentId: Long,
            id: ValueId,
        ): Outcome<Unit, CorrectionError> = edit(documentId) { _, _ -> remove(id) }

        override suspend fun restoreValue(
            documentId: Long,
            id: ValueId.Corrected,
        ): Outcome<Unit, CorrectionError> = edit(documentId) { _, _ -> restore(id) }

        override suspend fun confirmValue(
            documentId: Long,
            id: ValueId,
        ): Outcome<Unit, CorrectionError> = edit(documentId) { _, _ -> confirm(id) }

        override suspend fun useLines(
            documentId: Long,
            lines: Set<LineRef>,
            field: FieldRef,
        ): Outcome<Unit, CorrectionError> {
            if (field.isUnnamed()) return Outcome.Failure(CorrectionError.EmptyName)
            return edit(documentId) { content, currentRules ->
                val chosen = database.linesOf(content, lines)
                val text = chosen.joinToString(" ") { (_, line) -> line.text.trim() }
                if (text.isBlank()) return@edit Outcome.Failure(CorrectionError.NotFound)
                add(chosen.first().first, field.trimmed(), currentRules.singleValue(field, text) ?: text)
            }
        }

        override suspend fun renameFreeField(
            documentId: Long,
            id: ValueId.Corrected,
            name: String,
        ): Outcome<Unit, CorrectionError> =
            if (name.isBlank()) {
                Outcome.Failure(CorrectionError.EmptyName)
            } else {
                edit(documentId) { _, _ -> rename(id, name) }
            }

        override suspend fun convertFreeField(
            documentId: Long,
            name: String,
            definition: CustomFieldDefinition,
        ): Outcome<Long, CustomFieldError> {
            (compileCustomField(definition) as? CustomFieldResult.Invalid)?.let { return Outcome.Failure(it.error) }
            return database.writeSafely(CustomFieldError::Storage) {
                val field = FieldRef.Free(name.trim()).storageKey()
                val values = database.corrections().of(documentId).filter { it.state.field == field }
                if (values.isEmpty()) return@writeSafely Outcome.Failure(CustomFieldError.NotFound)
                val created = database.createCustomField(name, definition)
                if (created is Outcome.Success) {
                    values.forEach {
                        val newField = FieldRef.Custom(created.value).storageKey()
                        database.corrections().save(it.copy(state = it.state.copy(field = newField)))
                    }
                    // Cancelling an older change would bring the free field back beside the new one.
                    database.history().clear(documentId)
                    database.refresh(documentId, rules.current())
                }
                created
            }
        }

        override suspend fun isDoubtful(
            field: FieldRef,
            value: String,
        ): Boolean = value.isNotBlank() && rules.current().isDoubtful(field, value.trim())

        private suspend fun edit(
            documentId: Long,
            change: suspend ValueEditor.(ContentSnapshot, ReadingRules) -> Outcome<Unit, CorrectionError>,
        ): Outcome<Unit, CorrectionError> {
            return database.writeSafely(CorrectionError::Storage) {
                val currentRules = rules.current()
                val content =
                    database.loadContent(documentId)?.takeIf { it.parts.isNotEmpty() }
                        ?: return@writeSafely Outcome.Failure(CorrectionError.NotFound)
                val editor = ValueEditor(content, currentRules, log)
                val result = editor.change(content, currentRules)
                if (result is Outcome.Success) database.refresh(documentId, currentRules, editor.changedPart)
                result
            }
        }
    }

private fun invalid(
    field: FieldRef,
    value: String,
): CorrectionError? =
    when {
        field.isUnnamed() -> CorrectionError.EmptyName
        value.isBlank() -> CorrectionError.EmptyValue
        else -> null
    }

private fun FieldRef.isUnnamed() = this is FieldRef.Free && name.isBlank()

private fun FieldRef.trimmed(): FieldRef = if (this is FieldRef.Free) FieldRef.Free(name.trim()) else this

/** The chosen lines in reading order, each with its part. */
private suspend fun IScanDatabase.linesOf(
    content: ContentSnapshot,
    chosen: Set<LineRef>,
): List<Pair<Long, OcrLineEntity>> =
    content.parts.flatMap { part ->
        part.images.filter { image -> chosen.any { it.imageId == image.id } }.flatMap { image ->
            reading()
                .lines(image.id)
                .filter { LineRef(image.id, it.block, it.line) in chosen }
                .map { part.part.id to it }
        }
    }
