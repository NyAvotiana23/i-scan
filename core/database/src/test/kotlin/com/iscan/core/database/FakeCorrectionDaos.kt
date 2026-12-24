package com.iscan.core.database

internal class FakeCorrectionDao : CorrectionDao {
    val rows = sortedMapOf<Long, CorrectionEntity>()
    private var lastId = 0L

    override suspend fun of(documentId: Long) = rows.values.filter { it.state.documentId == documentId }

    override suspend fun ofField(field: String) = rows.values.filter { it.state.field == field }

    override suspend fun textOf(imageId: Long) =
        rows.values.firstOrNull { it.state.imageId == imageId && it.state.field == TEXT_FIELD }

    override suspend fun save(correction: CorrectionEntity): Long {
        val id = if (correction.id == 0L) ++lastId else correction.id
        rows[id] = correction.copy(id = id)
        return id
    }

    override suspend fun delete(id: Long) {
        rows.remove(id)
    }

    override suspend fun deleteValues(documentId: Long) = error("Tested on a real database")

    override suspend fun markForReview(
        documentId: Long,
        partId: Long,
    ) = error("Tested on a real database")
}

internal class FakeHistoryDao : HistoryDao {
    private val changes = mutableListOf<CorrectionHistoryEntity>()
    private var lastId = 0L

    override suspend fun save(change: CorrectionHistoryEntity) {
        val index = changes.indexOfFirst { it.id == change.id }
        if (index >= 0) changes[index] = change else changes += change.copy(id = ++lastId)
    }

    override suspend fun of(documentId: Long) = changes.filter { it.ownerId == documentId }

    override suspend fun isPresent(documentId: Long) = changes.any { it.ownerId == documentId }

    override suspend fun last(
        documentId: Long,
        correctionId: Long?,
    ) = changes.lastOrNull { it.ownerId == documentId && (correctionId == null || it.correctionId == correctionId) }

    override suspend fun delete(id: Long) {
        changes.removeAll { it.id == id }
    }

    override suspend fun clear(documentId: Long) {
        changes.removeAll { it.ownerId == documentId }
    }

    override suspend fun clearField(field: String) = error("Tested on a real database")

    override suspend fun trim(documentId: Long) = Unit
}
