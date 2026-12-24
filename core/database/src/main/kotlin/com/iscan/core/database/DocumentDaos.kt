package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
internal interface DocumentDao {
    @Query(
        """
        SELECT Document.id, Document.categoryId, Counter.prefix, Document.number, Document.label,
            Document.addedAt, Document.zoneId,
            (SELECT COUNT(*) FROM Part WHERE Part.documentId = Document.id) AS partCount,
            (SELECT ScanImage.fileName FROM Part JOIN ScanImage ON ScanImage.partId = Part.id
                WHERE Part.documentId = Document.id
                ORDER BY Part.position, ScanImage.position LIMIT 1) AS firstFile,
            (SELECT GROUP_CONCAT(DISTINCT ScanImage.ocrStatus) FROM Part
                JOIN ScanImage ON ScanImage.partId = Part.id
                WHERE Part.documentId = Document.id) AS statuses
        FROM Document JOIN Counter ON Counter.categoryId = Document.categoryId
        WHERE :categoryId IS NULL OR Document.categoryId = :categoryId
        ORDER BY Document.addedAt DESC, Document.id DESC
        """,
    )
    fun observeSummaries(categoryId: Long?): Flow<List<DocumentSummaryRow>>

    @Transaction
    @Query("SELECT * FROM Document WHERE id = :id")
    fun observe(id: Long): Flow<DocumentWithParts?>

    /** Oldest first, so that moved documents are numbered in the order they were added. */
    @Query("SELECT * FROM Document WHERE id IN (:ids) ORDER BY addedAt, id")
    suspend fun find(ids: Collection<Long>): List<DocumentEntity>

    @Query(
        """
        SELECT Document.id, Counter.prefix, Document.number
        FROM Document JOIN Counter ON Counter.categoryId = Document.categoryId
        WHERE Document.id = :id
        """,
    )
    suspend fun reference(id: Long): DocumentReferenceRow?

    @Query("SELECT id FROM Document WHERE categoryId = :categoryId")
    suspend fun idsIn(categoryId: Long): List<Long>

    @Query(
        """
        SELECT Document.id, Counter.prefix, Document.number
        FROM Document JOIN Counter ON Counter.categoryId = Document.categoryId
        WHERE Document.id IN (:ids)
            AND (SELECT COUNT(*) FROM Part WHERE Part.documentId = Document.id) > :limit
        ORDER BY Document.addedAt, Document.id
        """,
    )
    suspend fun longerThan(
        limit: Int,
        ids: Collection<Long>,
    ): List<DocumentReferenceRow>

    @Insert
    suspend fun insert(document: DocumentEntity): Long

    @Query("UPDATE Document SET categoryId = :categoryId, number = :number WHERE id = :id")
    suspend fun move(
        id: Long,
        categoryId: Long,
        number: Int,
    )

    @Query("DELETE FROM Document WHERE id IN (:ids)")
    suspend fun delete(ids: Collection<Long>)
}

@Dao
internal interface PartDao {
    @Query("SELECT * FROM Part WHERE documentId = :documentId ORDER BY position")
    suspend fun partsOf(documentId: Long): List<PartEntity>

    @Query("SELECT * FROM Part WHERE id = :id")
    suspend fun find(id: Long): PartEntity?

    @Insert
    suspend fun insert(part: PartEntity): Long

    @Query("UPDATE Part SET position = :position WHERE id = :id")
    suspend fun setPosition(
        id: Long,
        position: Int,
    )

    @Query("DELETE FROM Part WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
internal interface ScanImageDao {
    @Query("SELECT * FROM ScanImage WHERE partId = :partId ORDER BY position")
    suspend fun imagesOf(partId: Long): List<ScanImageEntity>

    @Query(
        """
        SELECT ScanImage.fileName FROM ScanImage JOIN Part ON Part.id = ScanImage.partId
        WHERE Part.documentId IN (:documentIds)
        """,
    )
    suspend fun fileNamesOf(documentIds: Collection<Long>): List<String>

    @Query("SELECT fileName FROM ScanImage")
    suspend fun allFileNames(): List<String>

    @Insert
    suspend fun insert(image: ScanImageEntity)

    @Query("DELETE FROM ScanImage WHERE partId = :partId")
    suspend fun deleteOf(partId: Long)
}
