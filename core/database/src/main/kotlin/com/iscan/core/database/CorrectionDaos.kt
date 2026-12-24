package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.iscan.core.model.CorrectedElement
import java.util.UUID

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
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(change: CorrectionHistoryEntity)

    @Query("SELECT * FROM CorrectionHistory WHERE ownerId = :documentId ORDER BY id")
    suspend fun of(documentId: Long): List<CorrectionHistoryEntity>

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

    /** Keeps the last actions, always whole. */
    @Query(
        """
        DELETE FROM CorrectionHistory WHERE ownerId = :documentId AND actionId NOT IN (
            SELECT actionId FROM CorrectionHistory WHERE ownerId = :documentId
            GROUP BY actionId ORDER BY MAX(id) DESC LIMIT $HISTORY_SIZE
        )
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

/**
 * Applies one action of the user and remembers how to cancel it. Use it once, inside a transaction: everything it
 * changes is cancelled together.
 */
internal class CorrectionLog(
    private val corrections: CorrectionDao,
    private val history: HistoryDao,
) {
    private val actionId = UUID.randomUUID().toString()

    /** What was done, to cancel it later; null while nothing has changed. */
    var action: CorrectedElement.Action? = null
        private set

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

    /** Cancels the last action, or the last one that changed [correctionId]. Returns the corrections it touched. */
    suspend fun undo(
        documentId: Long,
        correctionId: Long?,
    ): List<CorrectionState> =
        history.last(documentId, correctionId)?.let { undoAction(documentId, it.actionId) }.orEmpty()

    suspend fun undoAction(
        documentId: Long,
        id: String,
    ): List<CorrectionState> {
        val changes = history.of(documentId)
        val current = corrections.of(documentId).associateBy { it.id }
        return changes.filter { it.actionId == id }.mapNotNull { change ->
            val later = changes.filter { it.correctionId == change.correctionId && it.id > change.id }
            if (later.isEmpty()) goBack(change) else renameBack(change, current[change.correctionId], later)
            history.delete(change.id)
            change.before ?: current[change.correctionId]?.state
        }
    }

    private suspend fun goBack(change: CorrectionHistoryEntity) {
        if (change.before == null) {
            corrections.delete(change.correctionId)
        } else {
            corrections.save(CorrectionEntity(change.correctionId, change.before))
        }
    }

    /** The value changed again since its field was renamed: only the name goes back, here and in the history. */
    private suspend fun renameBack(
        change: CorrectionHistoryEntity,
        current: CorrectionEntity?,
        later: List<CorrectionHistoryEntity>,
    ) {
        val field = change.before?.field ?: return
        current?.let { corrections.save(it.copy(state = it.state.copy(field = field))) }
        later.forEach { history.save(it.copy(before = it.before?.copy(field = field))) }
    }

    private suspend fun remember(
        id: Long,
        documentId: Long,
        before: CorrectionState?,
    ) {
        history.save(
            CorrectionHistoryEntity(ownerId = documentId, actionId = actionId, correctionId = id, before = before),
        )
        history.trim(documentId)
        action = CorrectedElement.Action(actionId)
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
