package com.iscan.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Transaction
import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportResult
import com.iscan.core.model.ImportState
import com.iscan.core.model.StoredImport
import kotlinx.coroutines.flow.Flow

/** An import, from the confirmation of the user until its report has been read. */
@Entity(tableName = "ImportBatch")
internal data class ImportBatchEntity(
    @PrimaryKey val id: String,
    val state: ImportState,
    /** Files, category and grouping chosen by the user, in the format of the import module. */
    val plan: String,
    /** Document being created, to give up the one that stops the application each time. */
    val currentKey: String? = null,
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
)

/**
 * A document of an import that needs no more work: this is the progress of the import.
 *
 * It does not refer to the document itself: one deleted by the user during the import must not come back.
 */
@Entity(
    tableName = "ImportedDocument",
    foreignKeys = [
        ForeignKey(
            entity = ImportBatchEntity::class,
            parentColumns = ["id"],
            childColumns = ["importId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("importId")],
)
internal data class ImportedDocumentEntity(
    @PrimaryKey val key: String,
    val importId: String,
    /** Null when the document was created. */
    val error: String? = null,
    val failedUri: String? = null,
)

internal data class ImportWithResults(
    @Embedded val batch: ImportBatchEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["importId"])
    val documents: List<ImportedDocumentEntity>,
)

@Dao
internal interface ImportDao {
    /** There is never more than one. */
    @Transaction
    @Query("SELECT * FROM ImportBatch LIMIT 1")
    fun observe(): Flow<ImportWithResults?>

    @Query("SELECT EXISTS(SELECT 1 FROM ImportBatch)")
    suspend fun hasAny(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM ImportBatch WHERE id = :id AND state = 'RUNNING')")
    suspend fun isRunning(id: String): Boolean

    @Insert
    suspend fun insert(batch: ImportBatchEntity)

    @Insert
    suspend fun insert(document: ImportedDocumentEntity)

    @Query(
        """
        UPDATE ImportBatch
        SET attempts = CASE WHEN currentKey = :key THEN attempts + 1 ELSE 1 END, currentKey = :key
        WHERE id = :id
        """,
    )
    suspend fun start(
        id: String,
        key: String,
    )

    @Query("SELECT attempts FROM ImportBatch WHERE id = :id")
    suspend fun attempts(id: String): Int?

    @Query("UPDATE ImportBatch SET attempts = 0 WHERE id = :id")
    suspend fun resetAttempts(id: String)

    /** Does nothing if the state is not one of [from]. */
    @Query("UPDATE ImportBatch SET state = :to, attempts = 0 WHERE id = :id AND state IN (:from)")
    suspend fun change(
        id: String,
        from: Set<ImportState>,
        to: ImportState,
    )

    @Query("DELETE FROM ImportBatch WHERE id = :id AND state NOT IN ('RUNNING', 'SUSPENDED')")
    suspend fun delete(id: String)
}

internal fun ImportWithResults.toModel() =
    StoredImport(
        id = batch.id,
        state = batch.state,
        plan = batch.plan,
        results =
            documents.map { document ->
                ImportResult(document.key, document.error?.let { ImportFailure(it, document.failedUri) })
            },
    )
