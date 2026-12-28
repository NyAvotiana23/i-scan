package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import com.iscan.core.model.SearchScope
import kotlinx.coroutines.flow.Flow

/** Text of the images of a document, or of one of its parts when `partId` is not null. */
private const val IMAGES_OF =
    """
    SELECT ScanImage.id FROM ScanImage JOIN Part ON Part.id = ScanImage.partId
    WHERE Part.documentId = :documentId AND (:partId IS NULL OR Part.id = :partId)
    """

@Dao
internal interface ReadingDao {
    @Query("SELECT * FROM OcrResult WHERE imageId = :imageId")
    suspend fun result(imageId: Long): OcrResultEntity?

    @Query("SELECT * FROM OcrResult WHERE imageId IN ($IMAGES_OF)")
    suspend fun results(
        documentId: Long,
        partId: Long?,
    ): List<OcrResultEntity>

    @Query("SELECT * FROM DetectedCode WHERE imageId IN ($IMAGES_OF) ORDER BY id")
    suspend fun codes(
        documentId: Long,
        partId: Long?,
    ): List<DetectedCodeEntity>

    @Query("SELECT * FROM DetectedCode WHERE imageId = :imageId ORDER BY id")
    suspend fun codesOf(imageId: Long): List<DetectedCodeEntity>

    @Query("SELECT * FROM ExtractedField WHERE imageId IN ($IMAGES_OF) ORDER BY id")
    suspend fun values(
        documentId: Long,
        partId: Long?,
    ): List<ExtractedFieldEntity>

    @Query("SELECT * FROM OcrLine WHERE imageId = :imageId ORDER BY block, line")
    fun observeLines(imageId: Long): Flow<List<OcrLineEntity>>

    @Query("SELECT * FROM OcrLine WHERE imageId = :imageId ORDER BY block, line")
    suspend fun lines(imageId: Long): List<OcrLineEntity>
}

@Dao
internal interface ReadingWriteDao {
    @Insert
    suspend fun insertResult(result: OcrResultEntity)

    @Insert
    suspend fun insertLines(lines: List<OcrLineEntity>)

    @Insert
    suspend fun insertCodes(codes: List<DetectedCodeEntity>)

    @Insert
    suspend fun insertValues(values: List<ExtractedFieldEntity>)

    /** Also deletes the lines. */
    @Query("DELETE FROM OcrResult WHERE imageId = :imageId")
    suspend fun deleteResult(imageId: Long)

    @Query("DELETE FROM DetectedCode WHERE imageId = :imageId")
    suspend fun deleteCodes(imageId: Long)

    @Query("DELETE FROM ExtractedField WHERE imageId = :imageId")
    suspend fun deleteValues(imageId: Long)

    @Query("DELETE FROM ExtractedField WHERE field = :field")
    suspend fun deleteField(field: String)
}

@Dao
internal interface SearchDao {
    @Insert
    suspend fun insert(entry: SearchEntryEntity)

    @Query("DELETE FROM SearchEntry WHERE documentId = :documentId AND partId IS :partId")
    suspend fun delete(
        documentId: Long,
        partId: Long?,
    )

    @Query("DELETE FROM SearchEntry WHERE documentId = :documentId")
    suspend fun deleteAll(documentId: Long)

    /** Emits the documents that contain [expression], in the syntax of FTS4, in the entries of [scope]. */
    @Query(
        """
        SELECT DISTINCT SearchEntry.documentId
        FROM SearchIndex JOIN SearchEntry ON SearchEntry.id = SearchIndex.rowid
        WHERE SearchIndex MATCH :expression AND (:scope = 'EVERYTHING' OR SearchEntry.scope = :scope)
        """,
    )
    fun observeMatches(
        expression: String,
        scope: SearchScope,
    ): Flow<List<Long>>
}
