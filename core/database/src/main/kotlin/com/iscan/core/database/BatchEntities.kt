package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import com.iscan.core.model.BatchId
import com.iscan.core.model.SavedScan

private const val POSITION_SEPARATOR = ","

/**
 * Result of a batch, written in the same transaction as its images: a batch found here is never saved twice.
 *
 * No foreign key: the answer stays the same once the document is deleted.
 */
@Entity(tableName = "SavedBatch")
internal data class SavedBatchEntity(
    @PrimaryKey val id: String,
    val documentId: Long,
    /** Positions separated by commas. */
    val missingImages: String,
    /** True until the user has been told about this save. */
    val isToReport: Boolean,
)

@Dao
internal interface SavedBatchDao {
    @Insert
    suspend fun insert(batch: SavedBatchEntity)

    @Query("SELECT * FROM SavedBatch WHERE id = :id")
    suspend fun find(id: String): SavedBatchEntity?

    @Query("SELECT * FROM SavedBatch WHERE isToReport AND documentId IN (SELECT id FROM Document) ORDER BY rowid")
    suspend fun toReport(): List<SavedBatchEntity>

    @Query("UPDATE SavedBatch SET isToReport = 0 WHERE id IN (:ids)")
    suspend fun setReported(ids: Collection<String>)
}

/** Marks batches as saved, so that a newer scan is never overwritten by them. */
internal suspend fun SavedBatchDao.replace(
    ids: List<BatchId>,
    documentId: Long,
) = ids
    .filter { find(it.value) == null }
    .forEach { insert(SavedScan(documentId).toEntity(it.value, isToReport = false)) }

internal fun SavedBatchEntity.toModel() =
    SavedScan(
        documentId = documentId,
        missingImages = missingImages.split(POSITION_SEPARATOR).mapNotNull { it.toIntOrNull() },
    )

internal fun SavedScan.toEntity(
    batchId: String,
    isToReport: Boolean,
) = SavedBatchEntity(batchId, documentId, missingImages.joinToString(POSITION_SEPARATOR), isToReport)
