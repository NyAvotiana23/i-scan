package com.iscan.core.database

import com.iscan.core.model.CorrectionError
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldType
import com.iscan.core.model.FieldValue
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.Outcome
import org.junit.Assert.assertEquals

internal val PHONE = FieldRef.BuiltIn(FieldType.PHONE)
internal val EMAIL = FieldRef.BuiltIn(FieldType.EMAIL)

/** A document in memory whose images can be read again, to check what remains of the corrections. */
internal class EditedDocument(
    private val organization: Organization,
    vararg texts: String,
    var rules: ReadingRules = ReadingRules("FR", emptyList()),
) {
    val corrections = FakeCorrectionDao()
    private val history = FakeHistoryDao()
    private var texts = texts.toList()

    /** Stands for a new recognition, new rules or a face scanned again: the values are found again. */
    fun readAgain(vararg texts: String) {
        this.texts = texts.toList()
    }

    suspend fun content(): DocumentContent = snapshot().toModel(rules)

    suspend fun sheet(index: Int = 0): FieldSheet = content().sheets[index]

    suspend fun values(
        field: FieldRef,
        sheet: Int = 0,
    ): List<FieldValue> =
        when (field) {
            FieldRef.Company -> sheet(sheet).companies
            else -> (sheet(sheet).fields + sheet(sheet).freeFields).filter { it.field == field }.flatMap { it.values }
        }

    suspend fun shown(
        field: FieldRef,
        sheet: Int = 0,
    ): List<String> = values(field, sheet).map { it.value }

    suspend fun edit(change: suspend ValueEditor.() -> Outcome<Unit, CorrectionError>) =
        assertEquals(Outcome.Success(Unit), tryEdit(change))

    suspend fun tryEdit(change: suspend ValueEditor.() -> Outcome<Unit, CorrectionError>) =
        ValueEditor(snapshot(), rules, CorrectionLog(corrections, history)).change()

    suspend fun undo(correctionId: Long? = null) = CorrectionLog(corrections, history).undo(DOCUMENT, correctionId)

    /** Part and image share the same number, from 1. */
    private suspend fun snapshot(): ContentSnapshot {
        val sources = texts.map<String, suspend () -> LabelSource> { text -> { LabelSource(OcrStatus.DONE, text) } }
        val label = automaticLabel(current = null, sources)
        val all = corrections.of(DOCUMENT)
        val company = all.firstOrNull { it.state.field == "COMPANY" && !it.state.isRemoved }?.state?.value
        return ContentSnapshot(
            document = DocumentEntity(DOCUMENT, 1, 1, company ?: label, 0, "Europe/Paris", DocumentSource.SCAN, label),
            organization = organization,
            parts = texts.indices.map { partOf(it + 1L) },
            results =
                byImage { id, text -> OcrResultEntity(id, text, "", 0) },
            codes = emptyMap(),
            values = byImage(::valuesOf),
            corrections = all,
            disabledFields = emptySet(),
            hasHistory = history.isPresent(DOCUMENT),
        )
    }

    private fun <T> byImage(create: (Long, String) -> T): Map<Long, T> =
        texts.withIndex().associate { (index, text) -> index + 1L to create(index + 1L, text) }

    private fun partOf(id: Long) =
        PartWithImages(
            PartEntity(id, DOCUMENT, id.toInt()),
            listOf(ScanImageEntity(id, id, 1, "$id.jpg", 1, 1, DocumentSource.SCAN)),
        )

    private fun valuesOf(
        imageId: Long,
        text: String,
    ) = rules.findAll(text, emptyList()).map {
        ExtractedFieldEntity(0, imageId, it.field, it.raw, it.key, isFromCorrection = false)
    }

    private companion object {
        const val DOCUMENT = 1L
    }
}
