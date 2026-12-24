package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query

private const val HISTORY_SIZE = 50

@Dao
internal interface CorrectionDao {
    @Query("SELECT * FROM Correction WHERE documentId = :documentId ORDER BY id")
    suspend fun of(documentId: Long): List<CorrectionEntity>

    /** Same name for a free field and a field: only the exact name matches. */
    @Query("SELECT * FROM Correction WHERE field = :field ORDER BY id")
    suspend fun ofField(field: String): List<CorrectionEntity>

    @Query("SELECT * FROM Correction WHERE imageId = :imageId AND field = '$TEXT_FIELD'")
    suspend fun textOf(imageId: Long): CorrectionEntity?

    /** Replacing is safe: no table depends on this one. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(correction: CorrectionEntity): Long

    @Query("DELETE FROM Correction WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM Correction WHERE documentId = :documentId AND field NOT IN ('$TEXT_FIELD', '$LABEL_FIELD')")
    suspend fun deleteValues(documentId: Long)

    /** Marks what the user should check once the face [partId] has changed. */
    @Query(
        """
        UPDATE Correction SET needsReview = 1
        WHERE documentId = :documentId AND NOT isRemoved AND field NOT IN ('$TEXT_FIELD', '$LABEL_FIELD')
            AND (partId = :partId OR (partId IS NULL AND (sourcePartId IS NULL OR sourcePartId = :partId)))
        """,
    )
    suspend fun markForReview(
        documentId: Long,
        partId: Long,
    )
}

@Dao
internal interface HistoryDao {
    @Insert
    suspend fun insert(change: CorrectionHistoryEntity)

    @Query("SELECT EXISTS(SELECT 1 FROM CorrectionHistory WHERE ownerId = :documentId)")
    suspend fun isPresent(documentId: Long): Boolean

    /** Returns the last change of a document, or of one correction when [correctionId] is not null. */
    @Query(
        """
        SELECT * FROM CorrectionHistory
        WHERE ownerId = :documentId AND (:correctionId IS NULL OR correctionId = :correctionId)
        ORDER BY id DESC LIMIT 1
        """,
    )
    suspend fun last(
        documentId: Long,
        correctionId: Long?,
    ): CorrectionHistoryEntity?

    @Query("DELETE FROM CorrectionHistory WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM CorrectionHistory WHERE ownerId = :documentId")
    suspend fun clear(documentId: Long)

    /** Clears the documents where cancelling would bring back [field], which no longer exists. */
    @Query(
        """
        DELETE FROM CorrectionHistory
        WHERE ownerId IN (SELECT ownerId FROM CorrectionHistory WHERE old_field = :field)
        """,
    )
    suspend fun clearField(field: String)

    @Query(
        """
        DELETE FROM CorrectionHistory WHERE ownerId = :documentId AND id NOT IN
            (SELECT id FROM CorrectionHistory WHERE ownerId = :documentId ORDER BY id DESC LIMIT $HISTORY_SIZE)
        """,
    )
    suspend fun trim(documentId: Long)
}

@Dao
internal interface DraftDao {
    @Query("SELECT * FROM Draft WHERE documentId = :documentId")
    suspend fun of(documentId: Long): List<DraftEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(draft: DraftEntity)

    @Query("DELETE FROM Draft WHERE documentId = :documentId AND element = :element")
    suspend fun delete(
        documentId: Long,
        element: String,
    )
}

/** Applies the changes of the user and remembers how to cancel them. Call it inside a transaction. */
internal class CorrectionLog(
    private val corrections: CorrectionDao,
    private val history: HistoryDao,
) {
    suspend fun insert(state: CorrectionState) {
        val id = corrections.save(CorrectionEntity(state = state))
        remember(id, state.documentId, before = null)
    }

    suspend fun update(
        current: CorrectionEntity,
        state: CorrectionState,
    ) {
        // Saving the same thing again is not a change to cancel.
        if (state.copy(modifiedAt = current.state.modifiedAt) == current.state) return
        corrections.save(current.copy(state = state))
        remember(current.id, state.documentId, current.state)
    }

    suspend fun delete(current: CorrectionEntity) {
        corrections.delete(current.id)
        remember(current.id, current.state.documentId, current.state)
    }

    /** Cancels the last change and returns the correction as it was after it, or null if there was no change. */
    suspend fun undo(
        documentId: Long,
        correctionId: Long?,
    ): CorrectionState? {
        val change = history.last(documentId, correctionId) ?: return null
        val current = corrections.of(documentId).firstOrNull { it.id == change.correctionId }
        if (change.before == null) {
            corrections.delete(change.correctionId)
        } else {
            corrections.save(CorrectionEntity(change.correctionId, change.before))
        }
        history.delete(change.id)
        return change.before ?: current?.state
    }

    private suspend fun remember(
        id: Long,
        documentId: Long,
        before: CorrectionState?,
    ) {
        history.insert(CorrectionHistoryEntity(ownerId = documentId, correctionId = id, before = before))
        history.trim(documentId)
    }
}

internal suspend fun CorrectionDao.labelOf(documentId: Long): CorrectionEntity? =
    of(documentId).firstOrNull { it.state.field == LABEL_FIELD }

/** Saves the label of a document in pages, or removes it when [label] is null. */
internal suspend fun CorrectionLog.saveLabel(
    current: CorrectionEntity?,
    documentId: Long,
    label: String?,
) {
    val state =
        CorrectionState(
            documentId = documentId,
            field = LABEL_FIELD,
            value = label,
            modifiedAt = System.currentTimeMillis(),
        )
    when {
        label == null -> current?.let { delete(it) }
        current == null -> insert(state)
        else -> update(current, state)
    }
}
