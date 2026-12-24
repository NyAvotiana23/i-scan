package com.iscan.core.database

import com.iscan.core.model.BatchChange
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Organization

// What happens to the corrections when the faces or the category of a document change.
// Call these functions inside the transaction of the change.

/** Text the user corrected on a face, kept for its next scan; null when nothing was corrected. */
internal suspend fun IScanDatabase.correctedTextOf(partId: Long): String? {
    val images = images().imagesOf(partId)
    val corrections = images.map { corrections().textOf(it.id)?.state?.value }
    if (corrections.all { it == null }) return null
    // A face in several photos is replaced by a single one, which gets the whole text.
    return images.indices
        .map { corrections[it] ?: reading().result(images[it].id)?.text.orEmpty() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
}

/** Keeps the corrections of a face scanned again and asks the user to check them. */
internal suspend fun IScanDatabase.keepCorrections(
    part: PartEntity,
    correctedText: String?,
    newImageId: Long,
) {
    history().clear(part.documentId)
    corrections().markForReview(part.documentId, part.id)
    if (correctedText != null) {
        val state =
            CorrectionState(
                documentId = part.documentId,
                imageId = newImageId,
                field = TEXT_FIELD,
                value = correctedText,
                needsReview = true,
                modifiedAt = System.currentTimeMillis(),
            )
        corrections().save(CorrectionEntity(state = state))
    }
}

/** Moves the corrections between the document and its pages when the organization changes. */
internal suspend fun IScanDatabase.moveCorrections(
    before: ContentSnapshot,
    organization: Organization,
    extraCompanyName: (Int) -> String,
) {
    if (before.organization == organization) return
    val documentId = before.document.id
    val values = before.corrections.map { it.state }.filter { it.field != TEXT_FIELD && it.field != LABEL_FIELD }
    val company = values.firstOrNull { it.field == FieldRef.Company.storageKey() && !it.isRemoved }
    val moved =
        if (organization == Organization.PAGES) {
            // The corrected name was also the label: it must not disappear from the exported names.
            if (company != null && before.label == null) saveLabel(company)
            values.toPages(before.parts.map { part -> before.pageValues(part.part.id, values) })
        } else {
            val states = values.toFaces(before.parts.map { it.part.id }, before.shownValues(values), extraCompanyName)
            val main = states.firstOrNull { it.field == FieldRef.Company.storageKey() && !it.isRemoved }
            before.label?.takeIf { it.state.value == main?.value }?.let { corrections().delete(it.id) }
            states
        }
    corrections().deleteValues(documentId)
    moved.forEach { corrections().save(CorrectionEntity(state = it)) }
    history().clear(documentId)
}

private suspend fun IScanDatabase.saveLabel(company: CorrectionState) {
    val state =
        CorrectionState(
            documentId = company.documentId,
            field = LABEL_FIELD,
            value = company.value,
            modifiedAt = company.modifiedAt,
        )
    corrections().save(CorrectionEntity(state = state))
}

/** Values shown on the pages in the fields of [corrections], those of a field that is off included. */
private fun ContentSnapshot.shownValues(corrections: List<CorrectionState>): Map<String, List<AutomaticValue>> =
    corrections.map { it.field }.distinct().associateWith { field ->
        scopes().flatMap { scope ->
            mergeValues(automaticValues(scope, field), correctionsOf(scope, field)).map {
                val key = it.correction?.state?.valueKey ?: it.automatic?.key
                AutomaticValue(it.value, key.orEmpty(), scope)
            }
        }
    }

/** Computes what depends on the images of [change]. The text corrected on a face scanned again is read at once. */
internal suspend fun IScanDatabase.refreshAfter(
    change: BatchChange,
    applied: AppliedChange,
    rules: ReadingRules,
) {
    if (change is BatchChange.ReplacePart) images().imagesOf(applied.partId).forEach { extractValues(it.id, rules) }
    refresh(applied.documentId, rules, applied.partId)
}

private fun ContentSnapshot.pageValues(
    partId: Long,
    corrections: List<CorrectionState>,
) = PageValues(partId, corrections.map { it.field }.distinct().associateWith { automaticValues(partId, it) })
