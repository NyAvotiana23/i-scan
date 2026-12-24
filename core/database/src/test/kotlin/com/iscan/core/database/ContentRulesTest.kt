package com.iscan.core.database

import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.model.OcrStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private val COMPANY = FieldRef.Company.storageKey()

/** Moves between faces and pages, label and search words. */
class ContentRulesTest {
    private val read = AutomaticValue("01 23 45 67 89", "+33123456789", partId = 1)

    private fun correction(
        field: String,
        value: String?,
        partId: Long? = null,
        original: AutomaticValue? = null,
    ) = CorrectionState(
        documentId = 1,
        partId = partId,
        field = field,
        originalRaw = original?.raw,
        originalKey = original?.key,
        value = value,
        valueKey = value?.lowercase(),
        isRemoved = value == null,
        modifiedAt = 0,
    )

    @Test
    fun theCompanyAndFreeFieldsGoToTheFirstPage() {
        val pages = listOf(PageValues(1, emptyMap()), PageValues(2, emptyMap()))
        val free = correction("FREE:Hall", "4")

        val moved = listOf(correction(COMPANY, "Martin").copy(sourcePartId = 2), free).toPages(pages)

        assertEquals(listOf(1L, 1L), moved.map { it.partId })
    }

    @Test
    fun aRemovedValueStaysHiddenOnEveryPageAndAChangedOneWhereItWasRead() {
        val pages = List(3) { PageValues(it + 1L, if (it == 1) mapOf("PHONE" to listOf(read)) else emptyMap()) }

        val removed = listOf(correction("PHONE", value = null, original = read)).toPages(pages)
        val changed = listOf(correction("PHONE", "x", original = read)).toPages(pages)

        assertEquals(listOf(1L, 2L, 3L), removed.map { it.partId })
        assertEquals(listOf(2L), changed.map { it.partId })
    }

    @Test
    fun theNextCompaniesBecomeFreeFields() {
        val pages =
            listOf(
                correction(COMPANY, "Gamma", partId = 9),
                correction(COMPANY, "Alpha", partId = 7),
                correction(COMPANY, "Beta", partId = 7),
            )

        val moved = pages.toFaces(pageIds = listOf(7, 9), shown = emptyMap()) { "Entreprise $it" }

        assertEquals(
            listOf(COMPANY to "Alpha", "FREE:Entreprise 2" to "Beta", "FREE:Entreprise 3" to "Gamma"),
            moved.map { it.field to it.value },
        )
        assertEquals(listOf(null, null, null), moved.map { it.partId })
    }

    @Test
    fun goingToPagesAndBackLosesNothing() {
        val start =
            listOf(
                correction(COMPANY, "Alpha"),
                correction("PHONE", value = null, original = read),
                correction("EMAIL", "a@b.fr"),
            )
        val pages = List(3) { PageValues(it + 1L, emptyMap()) }

        val back = start.toPages(pages).toFaces(pages.map { it.partId }, shown = emptyMap()) { "Entreprise $it" }

        assertEquals(start.toSet(), back.map { it.copy(sourcePartId = null) }.toSet())
    }

    @Test
    fun theLabelIsTheFirstReadableLineInOrder() =
        runTest {
            fun source(
                text: String?,
                status: OcrStatus = OcrStatus.DONE,
            ): suspend () -> LabelSource = { LabelSource(status, text) }
            val waiting = source(text = null, OcrStatus.PENDING)

            assertEquals("Verso", automaticLabel("Ancien", listOf(source("--"), source("Verso"))))
            assertEquals("Ancien", automaticLabel("Ancien", listOf(waiting, source("Verso"))))
            assertEquals("Recto", automaticLabel("Ancien", listOf(source("Recto"), waiting)))
            assertEquals("Verso", automaticLabel("Ancien", listOf(source(null, OcrStatus.ERROR), source("Verso"))))
            assertEquals(null, automaticLabel("Ancien", listOf(source(""))))
        }

    @Test
    fun nothingTypedInTheSearchIsAnOperator() {
        assertEquals(listOf("\"hotel*\"", "\"coeur*\""), searchExpressions("  Hôtel CŒUR "))
        assertEquals(listOf("\"flyer 001*\""), searchExpressions("flyer-001"))
        assertEquals(listOf("\"or*\"", "\"near 2*\""), searchExpressions("OR \"NEAR/2* (("))
        assertEquals(emptyList<String>(), searchExpressions("*\"'?"))
    }

    @Test
    fun everyFieldIsFoundAgainFromItsStoredName() {
        val fields =
            FieldType.entries.map { FieldRef.BuiltIn(it) } +
                listOf(FieldRef.Company, FieldRef.Custom(12), FieldRef.Free("Hall : 4"))

        assertEquals(fields, fields.map { fieldRefOf(it.storageKey()) })
    }

    @Test
    fun aRemovalIsForgottenWhenAnotherPageStillShowsTheValue() {
        val removed = listOf(correction("PHONE", value = null, partId = 1, original = read))

        val hidden = removed.toFaces(listOf(1, 2), shown = emptyMap()) { "$it" }
        val visible = removed.toFaces(listOf(1, 2), shown = mapOf("PHONE" to listOf(read.copy(partId = 2)))) { "$it" }

        assertEquals(1, hidden.size)
        assertEquals(emptyList<CorrectionState>(), visible)
    }
}
