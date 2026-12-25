package com.iscan.core.model

private const val SEPARATOR = ","
private const val CUSTOM_PREFIX = "CUSTOM:"

/** Text form of a choice of columns, for the settings and the presets. */
fun List<ExportColumn>.toStorage(): String =
    joinToString(SEPARATOR) { column ->
        when (column) {
            is ExportColumn.Provided -> column.name
            is ExportColumn.Custom -> "$CUSTOM_PREFIX${column.fieldId}"
        }
    }

/** Reverse of [toStorage]. A column that this version does not know is left out. */
fun exportColumnsOf(storage: String): List<ExportColumn> =
    storage.split(SEPARATOR).mapNotNull { name ->
        if (name.startsWith(CUSTOM_PREFIX)) {
            name.removePrefix(CUSTOM_PREFIX).toLongOrNull()?.let(ExportColumn::Custom)
        } else {
            ExportColumn.Provided.entries.firstOrNull { it.name == name }
        }
    }
