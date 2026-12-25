package com.iscan.core.ui.testing

import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.CorrectionOutcome
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldValue
import com.iscan.core.model.LineRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueOrigin
import com.iscan.core.model.ValueRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Content of one document in memory. Only the company and the texts really change; the rest is recorded in [calls].
 * Refuses what [refusal] says, and otherwise accepts everything.
 */
class FakeContentRepository(
    content: DocumentContent? = null,
    lines: Map<Long, List<TextLine>> = emptyMap(),
) : ContentRepository,
    ValueRepository {
    val content = MutableStateFlow(content)
    val lines = MutableStateFlow(lines)
    var refusal: CorrectionError? = null

    /** False when saving finds nothing to change. */
    var hasEffect = true
    var doubtfulValues = emptySet<String>()

    /** Changes received, such as `remove Corrected(correctionId=1)`. */
    val calls = mutableListOf<String>()

    override fun observe(documentId: Long): Flow<DocumentContent?> = content

    override fun observeLines(imageId: Long): Flow<List<TextLine>> = lines.map { it[imageId].orEmpty() }

    override suspend fun correctText(
        imageId: Long,
        text: String,
    ): CorrectionOutcome = record("correctText $imageId $text") { setText(imageId, text) }

    override suspend fun restoreText(imageId: Long): CorrectionOutcome =
        record("restoreText $imageId") { setText(imageId, null) }

    override suspend fun confirmText(imageId: Long): CorrectionOutcome = record("confirmText $imageId")

    override suspend fun setLabel(
        documentId: Long,
        label: String?,
    ): CorrectionOutcome =
        record("setLabel $label") { content.update { it?.copy(label = label, isLabelManual = label != null) } }

    override suspend fun undo(
        documentId: Long,
        element: CorrectedElement?,
    ): Outcome<Boolean, CorrectionError> {
        refusal?.let { return Outcome.Failure(it) }
        calls += "undo $element"
        return Outcome.Success(content.value?.canUndo == true)
    }

    override suspend fun rerunOcr(imageIds: Set<Long>): Outcome<Unit, CorrectionError> {
        refusal?.let { return Outcome.Failure(it) }
        calls += "rerunOcr $imageIds"
        return Outcome.Success(Unit)
    }

    override suspend fun addValue(
        documentId: Long,
        partId: Long?,
        field: FieldRef,
        value: String,
    ): CorrectionOutcome = record("add $partId $field $value") { setCompany(field, value) }

    override suspend fun changeValue(
        documentId: Long,
        id: ValueId,
        value: String,
    ): CorrectionOutcome = record("change $id $value")

    override suspend fun removeValue(
        documentId: Long,
        id: ValueId,
    ): CorrectionOutcome = record("remove $id")

    override suspend fun restoreValue(
        documentId: Long,
        id: ValueId.Corrected,
    ): CorrectionOutcome = record("restore $id")

    override suspend fun confirmValue(
        documentId: Long,
        id: ValueId,
    ): CorrectionOutcome = record("confirm $id")

    override suspend fun useLines(
        documentId: Long,
        lines: Set<LineRef>,
        field: FieldRef,
    ): CorrectionOutcome {
        val all =
            this.lines.value.flatMap { (imageId, read) ->
                read.map {
                    LineRef(imageId, it.block, it.line) to
                        it.text
                }
            }
        val text = all.filter { it.first in lines }.joinToString(" ") { it.second }
        return record("use $field $text") { setCompany(field, text) }
    }

    override suspend fun renameFreeField(
        documentId: Long,
        id: ValueId.Corrected,
        name: String,
        value: String,
    ): CorrectionOutcome = record("rename $id $name $value")

    override suspend fun convertFreeField(
        documentId: Long,
        name: String,
        definition: CustomFieldDefinition,
    ): Outcome<Long, CustomFieldError> {
        calls += "convert $name"
        return Outcome.Success(1)
    }

    override suspend fun isDoubtful(
        field: FieldRef,
        value: String,
    ): Boolean = value in doubtfulValues

    private fun record(
        call: String,
        change: () -> Unit = {},
    ): CorrectionOutcome {
        refusal?.let { return Outcome.Failure(it) }
        calls += call
        change()
        return Outcome.Success(CorrectedElement.Action(call).takeIf { hasEffect })
    }

    private fun setText(
        imageId: Long,
        text: String?,
    ) = content.update { current ->
        current?.copy(
            parts =
                current.parts.map { part ->
                    part.copy(
                        images = part.images.map { if (it.imageId == imageId) it.copy(correctedText = text) else it },
                    )
                },
        )
    }

    private fun setCompany(
        field: FieldRef,
        value: String,
    ) {
        if (field != FieldRef.Company) return
        val company = sampleValue(value, ValueId.Corrected(1), ValueOrigin.MANUAL)
        content.update { current ->
            current?.copy(
                label = value,
                sheets = current.sheets.map { sheet: FieldSheet -> sheet.copy(companies = listOf(company)) },
            )
        }
    }
}

fun sampleValue(
    value: String,
    id: ValueId,
    origin: ValueOrigin = ValueOrigin.RULE,
    needsReview: Boolean = false,
    original: String? = null,
): FieldValue =
    FieldValue(
        id = id,
        value = value,
        origin = origin,
        needsReview = needsReview,
        isDoubtful = false,
        original = original,
        sourcePartId = null,
    )
