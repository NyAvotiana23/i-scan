package com.iscan.feature.document

import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldValue
import com.iscan.core.model.FieldValues
import com.iscan.core.model.ValueId

/** Something the user types. */
internal sealed interface EditTarget {
    data class Text(
        val imageId: Long,
    ) : EditTarget

    /** Only for a document in pages. */
    data object Label : EditTarget

    data class NewValue(
        val partId: Long?,
        val field: FieldRef,
    ) : EditTarget

    data class NewFreeField(
        val partId: Long?,
    ) : EditTarget

    data class Value(
        val id: ValueId,
        val field: FieldRef,
    ) : EditTarget
}

/** What is in the text fields. [name] is only used by the free fields. */
internal data class EditInput(
    val value: String,
    val name: String? = null,
) {
    /** The name is on a single line, so the first line break ends it. */
    fun toDraft(): String = if (name == null) value else "$name\n$value"

    companion object {
        fun fromDraft(
            draft: String,
            hasName: Boolean,
        ): EditInput =
            if (hasName) EditInput(draft.substringAfter('\n', ""), draft.substringBefore('\n')) else EditInput(draft)
    }
}

internal val EditTarget.hasName: Boolean
    get() = this is EditTarget.NewFreeField || (this is EditTarget.Value && field is FieldRef.Free)

/** Names a draft in the database. Changing this format would lose the drafts of the installed applications. */
internal val EditTarget.draftKey: String
    get() =
        when (this) {
            is EditTarget.Text -> "text:$imageId"
            EditTarget.Label -> "label"
            is EditTarget.NewValue -> "add:$partId:${field.draftKey}"
            is EditTarget.NewFreeField -> "free:$partId"
            is EditTarget.Value -> id.draftKey
        }

private val ValueId.draftKey: String
    get() =
        when (this) {
            is ValueId.Corrected -> "value:$correctionId"
            is ValueId.Automatic -> "value:$partId:${field.draftKey}:$key"
        }

private val FieldRef.draftKey: String
    get() =
        when (this) {
            FieldRef.Company -> "company"
            is FieldRef.BuiltIn -> type.name
            is FieldRef.Custom -> "custom-$fieldId"
            is FieldRef.Free -> "free-$name"
        }

/** Text to correct, or null when the element no longer exists. */
internal fun DocumentContent.inputOf(target: EditTarget): EditInput? =
    when (target) {
        is EditTarget.Text -> images.firstOrNull { it.imageId == target.imageId }?.let { EditInput(it.text) }
        EditTarget.Label -> EditInput(label.orEmpty())
        is EditTarget.NewValue -> EditInput("")
        is EditTarget.NewFreeField -> EditInput("", name = "")
        is EditTarget.Value -> valueOf(target)?.let { EditInput(it.value, (target.field as? FieldRef.Free)?.name) }
    }

private fun DocumentContent.valueOf(target: EditTarget.Value): FieldValue? =
    sheets.asSequence().flatMap { it.allValues }.firstOrNull { it.id == target.id }

/** Everything that could be typed in this document, to find what a draft was about. */
internal fun DocumentContent.editTargets(): Sequence<EditTarget> =
    sequence {
        yield(EditTarget.Label)
        images.forEach { yield(EditTarget.Text(it.imageId)) }
        sheets.forEach { sheet ->
            // In faces, a value belongs to the document but is typed over one of its faces.
            val partIds = if (sheet.partId == null) parts.map { it.partId } else listOf(sheet.partId)
            val fields = listOf(FieldRef.Company) + (sheet.fields + sheet.freeFields).map { it.field }
            partIds.forEach { partId ->
                yield(EditTarget.NewFreeField(partId))
                fields.forEach { yield(EditTarget.NewValue(partId, it)) }
            }
            sheet.companies.forEach { yield(EditTarget.Value(it.id, FieldRef.Company)) }
            (sheet.fields + sheet.freeFields).forEach { yieldAll(it.targets()) }
        }
    }

private fun FieldValues.targets() = values.map { EditTarget.Value(it.id, field) }

/** Face or page to show while [target] is edited, or null when any would do. */
internal fun DocumentContent.partIdOf(target: EditTarget): Long? =
    when (target) {
        is EditTarget.Text -> {
            parts.firstOrNull { part -> part.images.any { it.imageId == target.imageId } }?.partId
        }

        EditTarget.Label -> {
            null
        }

        is EditTarget.NewValue -> {
            target.partId
        }

        is EditTarget.NewFreeField -> {
            target.partId
        }

        is EditTarget.Value -> {
            valueOf(target)?.sourcePartId
                ?: sheets.firstOrNull { sheet -> sheet.allValues.any { it.id == target.id } }?.partId
        }
    }
