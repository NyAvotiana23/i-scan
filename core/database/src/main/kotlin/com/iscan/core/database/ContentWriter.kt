package com.iscan.core.database

import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldType
import com.iscan.core.model.FieldValues
import com.iscan.core.model.Organization
import com.iscan.core.model.PartContent
import com.iscan.core.model.SearchScope

// What must be computed again after a change. Call these functions inside the transaction of the change.

private val CONTACT_FIELDS = setOf(FieldRef.BuiltIn(FieldType.PHONE), FieldRef.BuiltIn(FieldType.EMAIL))

/** Finds the values of an image again, in its original text and in its corrected one. */
internal suspend fun IScanDatabase.extractValues(
    imageId: Long,
    rules: ReadingRules,
) {
    readingWriter().deleteValues(imageId)
    val codes = reading().codesOf(imageId).map { it.content }
    val original = reading().result(imageId)?.text
    val corrected = corrections().textOf(imageId)?.state?.value
    val values =
        rules.findAll(original.orEmpty(), codes).map { it.toEntity(imageId, isFromCorrection = false) } +
            corrected
                ?.let { rules.findAll(it, codes) }
                .orEmpty()
                .map { it.toEntity(imageId, isFromCorrection = true) }
    readingWriter().insertValues(values)
}

private fun FoundValue.toEntity(
    imageId: Long,
    isFromCorrection: Boolean,
) = ExtractedFieldEntity(
    imageId = imageId,
    field = field,
    raw = raw,
    valueKey = key,
    isFromCorrection = isFromCorrection,
)

/** Updates the label and the search index. In pages, only the index of [partId] when it is not null. */
internal suspend fun IScanDatabase.refresh(
    documentId: Long,
    rules: ReadingRules,
    partId: Long? = null,
) {
    refreshLabel(documentId)
    val isInFaces = loadDocument(documentId)?.organization == Organization.FACES
    val content = loadContent(documentId, partId.takeUnless { isInFaces })?.toModel(rules) ?: return
    val title = listOfNotNull(documents().reference(documentId)?.toModel()?.code, content.label)
    if (isInFaces) {
        search().deleteAll(documentId)
        index(documentId, partId = null, title, SearchScope.EVERYTHING)
        index(documentId, partId = null, content.parts.flatMap(::textsOf), SearchScope.TEXT)
        content.sheets.forEach { sheet -> indexValues(documentId, partId = null, rules, sheet) }
    } else {
        search().delete(documentId, partId = null)
        index(documentId, partId = null, title, SearchScope.EVERYTHING)
        content.parts.zip(content.sheets).forEach { (part, sheet) ->
            search().delete(documentId, part.partId)
            index(documentId, part.partId, textsOf(part), SearchScope.TEXT)
            indexValues(documentId, part.partId, rules, sheet)
        }
    }
}

private suspend fun IScanDatabase.index(
    documentId: Long,
    partId: Long?,
    texts: List<String>,
    scope: SearchScope,
) {
    if (texts.isEmpty()) return
    val content = searchable(texts.joinToString("\n"))
    search().insert(SearchEntryEntity(documentId = documentId, partId = partId, content = content, scope = scope))
}

private suspend fun IScanDatabase.indexValues(
    documentId: Long,
    partId: Long?,
    rules: ReadingRules,
    sheet: FieldSheet,
) {
    val (contacts, others) = (sheet.fields + sheet.freeFields).partition { it.field in CONTACT_FIELDS }
    index(documentId, partId, sheet.companies.map { it.value }, SearchScope.COMPANY)
    index(documentId, partId, contacts.flatMap(rules::textsOf), SearchScope.CONTACT)
    index(documentId, partId, others.flatMap(rules::textsOf), SearchScope.EVERYTHING)
}

private fun textsOf(part: PartContent): List<String> =
    part.images.flatMap { image -> listOf(image.text) + image.codes.map { it.content } }

private fun ReadingRules.textsOf(group: FieldValues): List<String> {
    val name = (group.field as? FieldRef.Free)?.name
    return listOfNotNull(name) + group.values.flatMap { searchForms(group.field, it.value) }
}

/** Computes the label from the corrections, or from the first readable line. */
private suspend fun IScanDatabase.refreshLabel(documentId: Long) {
    val (document, organization) = loadDocument(documentId) ?: return
    val corrections = corrections().of(documentId).map { it.state }
    val texts = corrections.filter { it.field == TEXT_FIELD }.associate { it.imageId to it.value.orEmpty() }
    val images =
        images().statesOf(documentId).map<ImageStateRow, suspend () -> LabelSource> { image ->
            // The texts are loaded one by one: the answer is nearly always on the first image, even in a long book.
            { LabelSource(image.status, texts[image.id] ?: reading().result(image.id)?.text) }
        }
    val automatic = automaticLabel(document.autoLabel, images)
    val decisive =
        if (organization == Organization.FACES) FieldRef.Company.storageKey() else LABEL_FIELD
    val manual = corrections.firstOrNull { it.field == decisive && !it.isRemoved }?.value
    documents().setLabel(documentId, label = manual ?: automatic, autoLabel = automatic)
}
