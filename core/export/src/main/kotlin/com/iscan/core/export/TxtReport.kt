package com.iscan.core.export

import com.iscan.core.model.CustomField
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import java.time.format.DateTimeFormatter

private const val NO_TEXT = "(aucun texte)"

/** `resultats.txt`. Its French words are a file format read by other tools, not interface texts. */
internal class TxtReport(
    private val customFields: List<CustomField>,
) {
    fun section(document: ExportDocument): String =
        buildString {
            val date = document.addedAt.format(DateTimeFormatter.BASIC_ISO_DATE).take(DATE_LENGTH)
            append("=== ${document.id} | $date | ${document.label} ===\n")
            document.rows().forEach { appendRow(it) }
        }

    private fun StringBuilder.appendRow(row: ExportRow) {
        val partTitle = if (row.document.isInPages) "PAGE" else "FACE"
        row.parts.forEach { part ->
            append("[$partTitle ${part.number}]\n${part.text().ifBlank { NO_TEXT }.trimEnd()}\n\n")
        }
        val lines = fieldLines(row)
        if (lines.isNotEmpty()) {
            // A book has one block per page: its title says which one.
            val page = if (row.document.isInPages) " PAGE ${row.parts.single().number}" else ""
            append("[CHAMPS$page]\n${lines.joinToString("\n")}\n\n")
        }
    }

    private fun fieldLines(row: ExportRow): List<String> {
        val values =
            listOf("Entreprise" to row.companies()) +
                FieldType.entries.map { it.label to row.values(FieldRef.BuiltIn(it)) } +
                customFields.map { it.name to row.values(FieldRef.Custom(it.id)) } +
                row.edits.freeFields.map { it.name to listOf(it.value) }
        return values
            .filter { (_, found) ->
                found.isNotEmpty()
            }.map { (label, found) -> "$label : ${found.joinValues()}" }
    }

    private companion object {
        /** BASIC_ISO_DATE also prints the offset. */
        const val DATE_LENGTH = 8
    }
}
