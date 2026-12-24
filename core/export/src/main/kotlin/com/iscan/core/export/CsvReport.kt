package com.iscan.core.export

private const val BYTE_ORDER_MARK = "\uFEFF"
private const val SEPARATOR = ";"
private const val LINE_END = "\r\n"

// https://owasp.org/www-community/attacks/CSV_Injection: a spreadsheet may run such a cell as a formula.
private const val FORMULA_STARTS = "=+-@\t\r\n＝＋－＠"
private const val QUOTED_CHARACTERS = ";\"\r\n"

/** `resultats.csv`, readable by a French Excel. */
internal class CsvReport(
    private val request: ExportRequest,
    private val maxFaces: Int,
) {
    private val columns =
        if (StandardColumn.DOCUMENT_ID in request.columns) {
            request.columns.distinct()
        } else {
            listOf(StandardColumn.DOCUMENT_ID) + request.columns.distinct()
        }

    fun header(): String = BYTE_ORDER_MARK + line(columns.flatMap(::headers))

    fun rows(document: ExportDocument): String {
        check(document.isInPages || document.parts.all { it.number <= maxFaces }) {
            "${document.id} has more faces than the export summary"
        }
        return document.scopes().joinToString("") { scope -> line(columns.flatMap { cells(it, scope) }) }
    }

    private fun faceNumbers() = 1..maxFaces

    private fun headers(column: ExportColumn): List<String> =
        if (column == FaceTextColumns) faceNumbers().map { "${column.header}_$it" } else listOf(column.header)

    private fun cells(
        column: ExportColumn,
        scope: ExportScope,
    ): List<String> =
        when (column) {
            is StandardColumn -> {
                listOf(column.read(scope))
            }

            // Two spellings of one number become equal once formatted.
            is ExportField -> {
                listOf(
                    scope
                        .values(column)
                        .map { format(column, it) }
                        .distinct()
                        .joinValues(),
                )
            }

            is CustomFieldColumn -> {
                listOf(scope.values(column.field).joinValues())
            }

            FaceTextColumns -> {
                faceNumbers().map { faceText(scope, it) }
            }
        }

    private fun faceText(
        scope: ExportScope,
        number: Int,
    ): String =
        if (scope.document.isInPages) {
            ""
        } else {
            scope.parts
                .find { it.number == number }
                ?.text()
                .orEmpty()
        }

    private fun format(
        field: ExportField,
        value: String,
    ): String =
        when (field) {
            ExportField.PHONES -> formatPhone(value, request.phoneRegion)
            ExportField.SIRET, ExportField.SIREN -> formatCompanyNumber(value)
            else -> value
        }

    private fun line(cells: List<String>) = cells.joinToString(SEPARATOR, postfix = LINE_END, transform = ::csvCell)
}

internal fun csvCell(value: String): String {
    val safe = if (value.firstOrNull()?.let { it in FORMULA_STARTS } == true) "'$value" else value
    return if (safe.any { it in QUOTED_CHARACTERS }) "\"${safe.replace("\"", "\"\"")}\"" else safe
}
