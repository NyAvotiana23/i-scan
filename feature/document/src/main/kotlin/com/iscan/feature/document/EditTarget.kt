package com.iscan.feature.document

import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldValue
import com.iscan.core.model.FieldValues
import com.iscan.core.model.ImageContent
import com.iscan.core.model.ValueId

/** Something the user types. */
internal sealed interface EditTarget {
    /** Not named by its image, which changes when the face is scanned again: the draft must survive that. */
    data class Text(
        val partId: Long,
        /** Place of the image in its face or page, from 0. */
        val position: Int,
    ) : EditTarget

    /** One line of [text], the others staying as they are. */
    data class Line(
        val text: Text,
        /** Place of the line in the text, from 0. */
        val index: Int,
    ) : EditTarget

    /** Lines typed by the user, added at the end of [text]. */
    data class NewLines(
        val text: Text,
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

/** Text of an image that is typed, as a whole or in part. */
internal val EditTarget.text: EditTarget.Text?
    get() =
        when (this) {
            is EditTarget.Text -> this
            is EditTarget.Line -> text
            is EditTarget.NewLines -> text
            else -> null
        }

internal val EditTarget.hasName: Boolean
    get() = this is EditTarget.NewFreeField || (this is EditTarget.Value && field is FieldRef.Free)

/** Names a draft in the database. Changing this format would lose the drafts of the installed applications. */
internal val EditTarget.draftKey: String
    get() =
        when (this) {
            is EditTarget.Text -> "text:$partId:$position"
            is EditTarget.Line -> "line:${text.partId}:${text.position}:$index"
            is EditTarget.NewLines -> "newlines:${text.partId}:${text.position}"
            EditTarget.Label -> "label"
            is EditTarget.NewValue -> "add:$partId:${field.draftKey}"
            is EditTarget.NewFreeField -> "free:$partId"
            is EditTarget.Value -> id.draftKey
        }

private val ValueId.draftKey: String
    get() =
        when (this) {
            is ValueId.Corrected -> "value:$correctionId"
            is ValueId.Automatic -> "value:$partId:${field.draftKey}:$key\n$value"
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
        is EditTarget.Text -> imageOf(target)?.let { EditInput(it.text) }
        is EditTarget.Line -> imageOf(target.text)?.lineTexts?.getOrNull(target.index)?.let { EditInput(it) }
        is EditTarget.NewLines -> imageOf(target.text)?.let { EditInput("") }
        EditTarget.Label -> EditInput(label.orEmpty())
        is EditTarget.NewValue -> EditInput("")
        is EditTarget.NewFreeField -> EditInput("", name = "")
        is EditTarget.Value -> inputOfValue(target)
    }

internal fun DocumentContent.imageOf(target: EditTarget.Text): ImageContent? =
    parts.firstOrNull { it.partId == target.partId }?.images?.getOrNull(target.position)

/** A new reading may no longer find an automatic value. What was typed in its place can still be saved. */
private fun DocumentContent.inputOfValue(target: EditTarget.Value): EditInput? {
    val value = valueOf(target)?.value ?: (target.id as? ValueId.Automatic)?.value
    return value?.let { EditInput(it, (target.field as? FieldRef.Free)?.name) }
}

private fun DocumentContent.valueOf(target: EditTarget.Value): FieldValue? =
    sheets.asSequence().flatMap { it.allValues }.firstOrNull { it.id == target.id }

/** Everything that could be typed in this document, to find what a draft was about. */
internal fun DocumentContent.editTargets(): Sequence<EditTarget> =
    sequence {
        yield(EditTarget.Label)
        parts.forEach { part ->
            part.images.forEachIndexed { position, image ->
                val text = EditTarget.Text(part.partId, position)
                yield(text)
                yield(EditTarget.NewLines(text))
                image.lineTexts
                    .orEmpty()
                    .indices
                    .forEach { yield(EditTarget.Line(text, it)) }
            }
        }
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

/** Element of an interrupted typing. An automatic value that is no longer found is known by its draft alone. */
internal fun DocumentContent.targetOfDraft(keys: Set<String>): EditTarget? =
    editTargets().firstOrNull { it.draftKey in keys } ?: keys.firstNotNullOfOrNull(::lostValue)

private fun DocumentContent.lostValue(draftKey: String): EditTarget? =
    sheets.firstNotNullOfOrNull { sheet ->
        val fields = listOf(FieldRef.Company) + sheet.fields.map { it.field }
        fields.firstNotNullOfOrNull { field ->
            val prefix = "value:${sheet.partId}:${field.draftKey}:"
            draftKey.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.let { rest ->
                val key = rest.substringBefore('\n')
                EditTarget.Value(ValueId.Automatic(sheet.partId, field, key, rest.substringAfter('\n')), field)
            }
        }
    }

private fun FieldValues.targets() = values.map { EditTarget.Value(it.id, field) }

/** Face or page to show while [target] is edited, or null when any would do. */
internal fun DocumentContent.partIdOf(target: EditTarget): Long? =
    when (target) {
        is EditTarget.Text -> {
            target.partId
        }

        is EditTarget.Line -> {
            target.text.partId
        }

        is EditTarget.NewLines -> {
            target.text.partId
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
