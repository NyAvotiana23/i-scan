package com.iscan.core.database

import com.iscan.core.model.DetectedCode
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldType
import com.iscan.core.model.FieldValue
import com.iscan.core.model.FieldValues
import com.iscan.core.model.ImageContent
import com.iscan.core.model.Organization
import com.iscan.core.model.PartContent
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.RemovedValue
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueOrigin
import java.time.Instant

private val COMPANY_FIELD = FieldRef.Company.storageKey()

internal fun ContentSnapshot.toModel(rules: ReadingRules): DocumentContent =
    DocumentContent(
        documentId = document.id,
        label = document.label,
        isLabelManual = organization == Organization.PAGES && label != null,
        parts = parts.map { part -> partContent(part) },
        sheets = scopes().map { sheet(it, rules) },
        canUndo = hasHistory,
        correctedAt = corrections.maxOfOrNull { it.state.modifiedAt }?.let(Instant::ofEpochMilli),
    )

private fun ContentSnapshot.partContent(part: PartWithImages) =
    PartContent(
        partId = part.part.id,
        position = part.part.position,
        images =
            part.images.map { image ->
                val correction = textCorrection(image.id)?.state
                ImageContent(
                    imageId = image.id,
                    status = image.ocrStatus,
                    originalText = results[image.id]?.text,
                    correctedText = correction?.value,
                    needsReview = correction?.needsReview == true,
                    codes = codes[image.id].orEmpty().map { DetectedCode(it.format, it.content) },
                )
            },
        originalValues =
            part.images
                .flatMap { values[it.id].orEmpty() }
                .filter { !it.isFromCorrection && it.field !in disabledFields }
                .distinctBy { it.field to it.valueKey }
                .groupBy({ fieldRefOf(it.field) }, { it.raw }),
        correctedAt =
            corrections
                .filter { it.state.partId == part.part.id || part.images.any { image -> image.id == it.state.imageId } }
                .maxOfOrNull { it.state.modifiedAt }
                ?.let(Instant::ofEpochMilli),
    )

private fun ContentSnapshot.sheet(
    scope: Long?,
    rules: ReadingRules,
): FieldSheet {
    val ofScope = corrections.filter { it.state.partId == scope && it.state.field !in setOf(TEXT_FIELD, LABEL_FIELD) }
    val freeFields = ofScope.filterNot { it.state.isRemoved }.map { fieldRefOf(it.state.field) }
    return FieldSheet(
        partId = scope,
        companies = companies(scope).map { it.toModel(scope, FieldRef.Company, rules) },
        fields = knownFields(rules).mapNotNull { (field, name) -> values(scope, field, name, rules) },
        freeFields =
            freeFields.filterIsInstance<FieldRef.Free>().distinct().map { field ->
                val values = merged(scope, field.storageKey()).map { it.toModel(scope, field, rules) }
                FieldValues(field, customName = null, values)
            },
        removed =
            ofScope.filter { it.state.isRemoved }.map {
                val value = it.state.value ?: it.state.originalRaw.orEmpty()
                RemovedValue(ValueId.Corrected(it.id), fieldRefOf(it.state.field), value)
            },
    )
}

private fun knownFields(rules: ReadingRules): List<Pair<FieldRef, String?>> =
    FieldType.entries.map { FieldRef.BuiltIn(it) to null } +
        rules.customFields.map { FieldRef.Custom(it.id) to it.name }

/** Null for a field that is off, unless the user typed something in it. */
private fun ContentSnapshot.values(
    scope: Long?,
    field: FieldRef,
    name: String?,
    rules: ReadingRules,
): FieldValues? {
    val key = field.storageKey()
    val values = merged(scope, key).map { it.toModel(scope, field, rules) }
    return FieldValues(field, name, values).takeIf { key !in disabledFields || values.isNotEmpty() }
}

/** In faces, the first readable line is proposed until the user decides. */
internal fun ContentSnapshot.companies(scope: Long?): List<MergedValue> {
    val decided = correctionsOf(scope, COMPANY_FIELD)
    val proposed = proposedCompany().takeIf { scope == null }
    return if (decided.isEmpty()) {
        listOfNotNull(proposed?.let { MergedValue(it, correction = null) })
    } else {
        decided.filterNot { it.state.isRemoved }.map { MergedValue(proposed, it) }
    }
}

private fun MergedValue.toModel(
    scope: Long?,
    field: FieldRef,
    rules: ReadingRules,
): FieldValue {
    if (correction == null) {
        val isCompany = field == FieldRef.Company
        return FieldValue(
            id = ValueId.Automatic(scope, field, automatic?.key.orEmpty(), value),
            value = value,
            origin = if (isCompany) ValueOrigin.OCR else ValueOrigin.RULE,
            needsReview = isCompany,
            // Rules only give values that pass the check.
            isDoubtful = false,
            original = null,
            sourcePartId = automatic?.partId,
        )
    }
    val original = if (field == FieldRef.Company) automatic?.raw else correction.state.originalRaw
    return FieldValue(
        id = ValueId.Corrected(correction.id),
        value = value,
        origin = ValueOrigin.MANUAL,
        needsReview = correction.state.needsReview,
        isDoubtful = rules.isDoubtful(field, value),
        original = original?.takeIf { it != value },
        sourcePartId = correction.state.sourcePartId,
    )
}

internal fun OcrLineEntity.toModel() = TextLine(block, line, text, confidence, box)

internal fun TextLine.toEntity(imageId: Long) =
    OcrLineEntity(imageId, block, line, text, confidence, RelativeBox(box.x, box.y, box.width, box.height))
