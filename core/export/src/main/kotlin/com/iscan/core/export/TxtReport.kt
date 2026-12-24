package com.iscan.core.export

import java.time.format.DateTimeFormatter

private const val NO_TEXT = "(aucun texte)"

/** `resultats.txt`. Its French words are a file format read by other tools, not interface texts. */
internal class TxtReport(
    private val customFields: List<ExportCustomField>,
) {
    fun section(document: ExportDocument): String =
        buildString {
            val date = document.addedAt.format(DateTimeFormatter.BASIC_ISO_DATE).take(DATE_LENGTH)
            append("=== ${document.id} | $date | ${document.label} ===\n")
            document.scopes().forEach { appendScope(it) }
        }

    private fun StringBuilder.appendScope(scope: ExportScope) {
        val partTitle = if (scope.document.isInPages) "PAGE" else "FACE"
        scope.parts.forEach { part ->
            append("[$partTitle ${part.number}]\n${part.text().ifBlank { NO_TEXT }.trimEnd()}\n\n")
        }
        val lines = fieldLines(scope)
        if (lines.isNotEmpty()) {
            // A book has one block per page: its title says which one.
            val page = if (scope.document.isInPages) " PAGE ${scope.parts.single().number}" else ""
            append("[CHAMPS$page]\n${lines.joinToString("\n")}\n\n")
        }
    }

    private fun fieldLines(scope: ExportScope): List<String> {
        val values =
            listOf("Entreprise" to scope.companies()) +
                ExportField.entries.map { it.label to scope.values(it) } +
                customFields.map { it.name to scope.values(it) } +
                scope.edits.freeFields.map { it.name to listOf(it.value) }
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
