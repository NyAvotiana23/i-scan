package com.iscan.core.export

import com.iscan.core.model.ExportContents
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportStore
import com.iscan.core.model.ExportedDocument
import com.iscan.core.model.FieldRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Documents in memory. [onRead] runs before each one is given. */
internal class FakeExportStore(
    vararg documents: ExportedDocument,
) : ExportStore {
    val all = MutableStateFlow(documents.toList())
    val unread = MutableStateFlow(0)
    var imageBytes = 0L
    var manualFields = emptySet<FieldRef>()
    var onRead: suspend (Long) -> Unit = {}

    override fun observeContents(scope: ExportScope): Flow<ExportContents> =
        if (unread.value > 0) unread.map { contents(scope) } else all.map { contents(scope) }

    private fun contents(scope: ExportScope): ExportContents {
        val chosen = all.value.filter { scope !is ExportScope.Selection || it.document.id in scope.documentIds }
        return ExportContents(
            documentIds = chosen.map { it.document.id },
            categoryIds = chosen.map { it.document.category.id }.toSet(),
            unreadCount = unread.value,
            maxFaces = 2,
            imageCount = chosen.sumOf { document -> document.document.parts.sumOf { it.images.size } },
            textBytes = 0,
        )
    }

    override suspend fun imageBytes(documentIds: List<Long>): Long = imageBytes

    override suspend fun manualFields(documentIds: List<Long>): Set<FieldRef> = manualFields

    override fun documents(documentIds: List<Long>): Flow<ExportedDocument> =
        flow {
            documentIds.forEach { id ->
                onRead(id)
                emit(checkNotNull(all.value.find { it.document.id == id }) { "Document $id no longer exists" })
            }
        }
}
