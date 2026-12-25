package com.iscan.core.export

import com.iscan.core.extraction.LibPhoneNumbers
import com.iscan.core.extraction.ValueFormatter
import com.iscan.core.model.CustomField
import com.iscan.core.model.ExportColumn
import com.iscan.core.model.ExportColumn.Provided
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType

private const val BYTE_ORDER_MARK = "\uFEFF"
private const val SEPARATOR = ";"
private const val LINE_END = "\r\n"

// https://owasp.org/www-community/attacks/CSV_Injection: a spreadsheet may run such a cell as a formula.
private const val FORMULA_STARTS = "=+-@\t\r\n＝＋－＠"
private const val QUOTED_CHARACTERS = ";\"\r\n"

/** `+44 20 7946 0958`, alone or with others: nothing a spreadsheet could calculate. */
private val PHONES = Regex("""\+\d{1,3}(?: \d+)+(?: \| \+?\d+(?: \d+)*)*""")

/** `+33 612 345 678`: a spreadsheet would read one large number, and lose the `+`. */
private val GROUPED_NUMBER = Regex("""\+\d{1,3}(?: \d{3})+""")

/** `resultats.csv`, readable by a French Excel. */
internal class CsvReport(
    request: ExportRequest,
    private val maxFaces: Int,
) {
    private val customFields = request.customFields.associateBy { it.id }
    private val formatter = ValueFormatter(LibPhoneNumbers(request.phoneRegion))

    /** Without the personal fields deleted since the columns were chosen. */
    private val columns =
        (listOf(Provided.DOCUMENT_ID).minus(request.columns.toSet()) + request.columns.distinct())
            .filter { it !is ExportColumn.Custom || it.fieldId in customFields }

    fun header(): String = BYTE_ORDER_MARK + line(columns.flatMap(::headers))

    fun rows(document: ExportDocument): String {
        check(document.isInPages || document.parts.all { it.number <= maxFaces }) {
            "${document.id} has more faces than the export summary"
        }
        return document.rows().joinToString("") { row -> line(columns.flatMap { cells(it, row) }) }
    }

    private fun faceNumbers() = 1..maxFaces

    private fun headers(column: ExportColumn): List<String> =
        when (column) {
            Provided.FACE_TEXTS -> faceNumbers().map { "${Provided.FACE_TEXTS.header}_$it" }
            is Provided -> listOf(column.header)
            is ExportColumn.Custom -> listOf(customField(column).header)
        }

    private fun cells(
        column: ExportColumn,
        row: ExportRow,
    ): List<String> =
        when (column) {
            Provided.FACE_TEXTS -> faceNumbers().map { faceText(row, it) }
            is Provided -> listOf(column.field?.let { fieldCell(row, it) } ?: row.read(column))
            is ExportColumn.Custom -> listOf(row.values(FieldRef.Custom(column.fieldId)).joinValues())
        }

    private fun customField(column: ExportColumn.Custom): CustomField = customFields.getValue(column.fieldId)

    /** Two spellings of one number become equal once formatted. */
    private fun fieldCell(
        row: ExportRow,
        field: FieldType,
    ): String =
        row
            .values(FieldRef.BuiltIn(field))
            .map { formatter.format(field, it) }
            .distinct()
            .joinValues()

    private fun faceText(
        row: ExportRow,
        number: Int,
    ): String =
        if (row.document.isInPages) {
            ""
        } else {
            row.parts
                .find { it.number == number }
                ?.text()
                .orEmpty()
        }

    private fun line(cells: List<String>) = cells.joinToString(SEPARATOR, postfix = LINE_END, transform = ::csvCell)
}

internal fun csvCell(value: String): String {
    val isPhone = PHONES.matches(value) && !GROUPED_NUMBER.matches(value)
    val isFormula = !isPhone && value.firstOrNull()?.let { it in FORMULA_STARTS } == true
    val safe = if (isFormula) "'$value" else value
    return if (safe.any { it in QUOTED_CHARACTERS }) "\"${safe.replace("\"", "\"\"")}\"" else safe
}
