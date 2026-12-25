package com.iscan.core.export

import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportScope
import com.iscan.core.model.exportColumnsOf
import com.iscan.core.model.toStorage
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.OffsetDateTime

/** The only export, as it is kept on the phone from the request until its result is closed. */
@Serializable
internal data class StoredExport(
    val id: String,
    /** Chosen once: file names depend on it, so another attempt replaces its own files. */
    val exportedAt: String,
    val content: ExportContent,
    val scope: StoredScope,
    val columns: String?,
    val documentsPerLot: Int?,
    val promptId: Long,
    val waitsForOcr: Boolean,
    val result: StoredResult? = null,
    val error: ExportError? = null,
    val isSaved: Boolean = false,
    val isShared: Boolean = false,
    val copy: StoredCopy? = null,
    val isSaveInterrupted: Boolean = false,
) {
    val isActive: Boolean
        get() = result == null && error == null

    fun columns() = columns?.let(::exportColumnsOf)
}

/** Files being written where the user wants them. Still there after a restart, the copy was interrupted. */
@Serializable
internal data class StoredCopy(
    /** Identifies the running application: another one was closed in the middle of its copy. */
    val process: String,
    /** Address whose permission was kept for this copy, to give it back. */
    val permission: String?,
    /** Addresses of the files, noted before the first byte. */
    val files: List<String> = emptyList(),
)

@Serializable
internal data class StoredResult(
    /** Names in the folder of this export. */
    val files: List<String>,
    val documentCount: Int,
    val totalBytes: Long,
    val prompt: String,
)

/** At most one kind of choice is set; none means every document. */
@Serializable
internal data class StoredScope(
    val categoryIds: Set<Long>? = null,
    val documentIds: Set<Long>? = null,
    val isPeriod: Boolean = false,
    val from: String? = null,
    val to: String? = null,
) {
    fun toModel(): ExportScope =
        when {
            categoryIds != null -> ExportScope.Categories(categoryIds)
            documentIds != null -> ExportScope.Selection(documentIds)
            isPeriod -> ExportScope.Period(from?.let(LocalDate::parse), to?.let(LocalDate::parse))
            else -> ExportScope.All
        }
}

internal fun ExportScope.toStorage(): StoredScope =
    when (this) {
        ExportScope.All -> StoredScope()
        is ExportScope.Categories -> StoredScope(categoryIds = ids)
        is ExportScope.Selection -> StoredScope(documentIds = documentIds)
        is ExportScope.Period -> StoredScope(isPeriod = true, from = from?.toString(), to = to?.toString())
    }

internal fun ExportOptions.toStorage(
    id: String,
    exportedAt: OffsetDateTime,
    waitsForOcr: Boolean,
) = StoredExport(
    id = id,
    exportedAt = exportedAt.toString(),
    content = content,
    scope = scope.toStorage(),
    columns = columns?.toStorage(),
    documentsPerLot = documentsPerLot,
    promptId = promptId,
    waitsForOcr = waitsForOcr,
)
