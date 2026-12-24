package com.iscan.core.database

import com.iscan.core.model.FieldRef

/** A value found by a rule, or the company proposed from the first line. */
internal data class AutomaticValue(
    val raw: String,
    val key: String,
    /** Null for the proposed company. */
    val partId: Long?,
)

/** A value to show: automatic, or decided by the user when [correction] is not null. */
internal data class MergedValue(
    val automatic: AutomaticValue?,
    val correction: CorrectionEntity?,
) {
    val value: String
        get() = correction?.state?.value ?: automatic?.raw.orEmpty()
}

/**
 * Whether this correction stands for [automatic], which must then not be shown.
 *
 * The written form is compared too: the key of a phone number changes with the region of the settings.
 */
internal fun CorrectionState.covers(automatic: AutomaticValue): Boolean =
    automatic.key == originalKey ||
        automatic.raw == originalRaw ||
        automatic.key == valueKey ||
        automatic.raw == value

/**
 * Applies the corrections of one field to its automatic values. This is the rule that protects the user's work:
 * whatever is read later, a manual value stays, and a removed one does not come back.
 *
 * A changed value takes the place of the automatic one; the values that replace nothing come last.
 */
internal fun mergeValues(
    automatic: List<AutomaticValue>,
    corrections: List<CorrectionEntity>,
): List<MergedValue> {
    val shown = mutableListOf<MergedValue>()
    val waiting = corrections.filterNot { it.state.isRemoved }.toMutableList()
    automatic.distinctBy { it.key }.forEach { value ->
        val covering = corrections.filter { it.state.covers(value) }
        if (covering.isEmpty()) {
            shown += MergedValue(value, correction = null)
        } else {
            covering.filter { it in waiting }.forEach {
                shown += MergedValue(value, it)
                waiting -= it
            }
        }
    }
    return shown + waiting.map { MergedValue(automatic = null, correction = it) }
}

/** Automatic values of a page, used to move the corrections. [values] is by field, see [storageKey]. */
internal data class PageValues(
    val partId: Long,
    val values: Map<String, List<AutomaticValue>>,
)

private val COMPANY_FIELD = FieldRef.Company.storageKey()

/** Gives the corrections of a document in faces to its pages. [pages] is not empty. */
internal fun List<CorrectionState>.toPages(pages: List<PageValues>): List<CorrectionState> =
    flatMap { correction ->
        val home = pages.firstOrNull { it.partId == correction.sourcePartId } ?: pages.first()
        val targets =
            when {
                correction.field == COMPANY_FIELD -> {
                    listOf(pages.first())
                }

                // A removed value must stay hidden on every page, even after a new reading.
                correction.isRemoved -> {
                    pages
                }

                correction.originalKey != null -> {
                    pages.filter { page -> page.values[correction.field].orEmpty().any(correction::covers) }
                }

                else -> {
                    emptyList()
                }
            }
        targets.ifEmpty { listOf(home) }.map { correction.copy(partId = it.partId, sourcePartId = it.partId) }
    }

/**
 * Gathers the corrections of the pages for a document in faces.
 *
 * A document has a single company: the next ones become free fields, named by [extraCompanyName] from 2.
 *
 * A removal is forgotten when a page still shows the value: it would disappear from the whole document.
 *
 * @param pageIds pages in order.
 * @param shown values shown on the pages, by field.
 */
internal fun List<CorrectionState>.toFaces(
    pageIds: List<Long>,
    shown: Map<String, List<AutomaticValue>>,
    extraCompanyName: (Int) -> String,
): List<CorrectionState> {
    val ordered = sortedBy { pageIds.indexOf(it.partId) }
    val (companies, values) = ordered.partition { it.field == COMPANY_FIELD }
    val others = values.filterNot { it.isRemoved && shown[it.field].orEmpty().any(it::covers) }
    val named =
        companies.filterNot { it.isRemoved }.mapIndexed { index, company ->
            if (index == 0) company else company.copy(field = FieldRef.Free(extraCompanyName(index + 1)).storageKey())
        }
    // Only the removal of a proposed company still means something once the document has faces again.
    val removed = companies.filter { it.isRemoved && it.originalRaw != null }.take(if (named.isEmpty()) 1 else 0)
    return (named + removed + others)
        .map { it.copy(partId = null, sourcePartId = it.sourcePartId ?: it.partId) }
        .distinctBy { listOf(it.field, it.isRemoved, it.originalKey, it.valueKey) }
}
