package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Query
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.OcrStatus
import kotlinx.coroutines.flow.Flow

/** An image waiting for a step of the queue. */
internal data class OcrTaskRow(
    val id: Long,
    val fileName: String,
    val quality: ImageQuality,
)

internal data class ImageStateRow(
    val id: Long,
    val status: OcrStatus,
)

private const val SELECT_TASK =
    """
    SELECT ScanImage.id, ScanImage.fileName, Category.quality
    FROM ScanImage JOIN Part ON Part.id = ScanImage.partId
        JOIN Document ON Document.id = Part.documentId
        JOIN Category ON Category.id = Document.categoryId
    """

@Dao
internal interface OcrTaskDao {
    /** The newest document first, so that a card does not wait for a whole book; failed images come last. */
    @Query(
        """
        $SELECT_TASK WHERE ScanImage.ocrStatus = 'PENDING'
        ORDER BY ScanImage.attempts, Document.addedAt DESC, Document.id DESC, Part.position, ScanImage.position
        LIMIT 1
        """,
    )
    suspend fun nextToRead(): OcrTaskRow?

    @Query("$SELECT_TASK WHERE ScanImage.ocrStatus IN ('DONE', 'NO_TEXT') AND NOT ScanImage.isReduced LIMIT 1")
    suspend fun nextToReduce(): OcrTaskRow?

    @Query("$SELECT_TASK WHERE ScanImage.isOutdated ORDER BY Document.id DESC, Part.position LIMIT 1")
    suspend fun nextToExtract(): OcrTaskRow?

    @Query("UPDATE ScanImage SET ocrStatus = 'RUNNING', attempts = attempts + 1 WHERE id = :id")
    suspend fun start(id: Long)

    @Query("UPDATE ScanImage SET ocrStatus = :status, attempts = 0, followUpAttempts = 0 WHERE id = :id")
    suspend fun finish(
        id: Long,
        status: OcrStatus,
    )

    /** Counts the interrupted attempts: an image that stops the application must not do it forever. */
    @Query(
        """
        UPDATE ScanImage SET ocrStatus = CASE WHEN attempts >= :maxAttempts THEN 'ERROR' ELSE 'PENDING' END
        WHERE ocrStatus = 'RUNNING' AND (:id IS NULL OR id = :id)
        """,
    )
    suspend fun retry(
        id: Long?,
        maxAttempts: Int,
    )

    /** Takes back the attempt of the step that was interrupted. */
    @Query(
        """
        UPDATE ScanImage SET
            attempts = attempts - (ocrStatus = 'RUNNING'),
            followUpAttempts = MAX(followUpAttempts - (ocrStatus != 'RUNNING'), 0),
            ocrStatus = CASE ocrStatus WHEN 'RUNNING' THEN 'PENDING' ELSE ocrStatus END
        WHERE id = :id
        """,
    )
    suspend fun release(id: Long)

    /** An image being read is left alone: its result will be new anyway. */
    @Query("UPDATE ScanImage SET ocrStatus = 'PENDING', attempts = 0 WHERE id IN (:ids) AND ocrStatus != 'RUNNING'")
    suspend fun readAgain(ids: Collection<Long>)

    @Query("UPDATE ScanImage SET isReduced = 1, followUpAttempts = 0 WHERE id = :id")
    suspend fun markReduced(id: Long)

    @Query("UPDATE ScanImage SET widthPx = :widthPx, heightPx = :heightPx WHERE id = :id")
    suspend fun resize(
        id: Long,
        widthPx: Int,
        heightPx: Int,
    )
}

/** Steps that follow a reading: reducing the image, and applying new rules to its text. */
@Dao
internal interface FollowUpDao {
    @Query("UPDATE ScanImage SET isOutdated = 1 WHERE id IN (SELECT imageId FROM OcrResult)")
    suspend fun markAll()

    @Query(
        """
        UPDATE ScanImage SET isOutdated = 1 WHERE id IN (SELECT imageId FROM OcrResult) AND partId IN
            (SELECT Part.id FROM Part JOIN Document ON Document.id = Part.documentId WHERE categoryId = :categoryId)
        """,
    )
    suspend fun markCategory(categoryId: Long)

    /** Marks the images where [field] was found. Call it before deleting the values. */
    @Query("UPDATE ScanImage SET isOutdated = 1 WHERE id IN (SELECT imageId FROM ExtractedField WHERE field = :field)")
    suspend fun markField(field: String)

    @Query("UPDATE ScanImage SET followUpAttempts = followUpAttempts + 1 WHERE id = :id")
    suspend fun start(id: Long)

    /** The image stays as it is. A reduction always comes before the other steps, so the attempts are its own. */
    @Query(
        """
        UPDATE ScanImage SET isReduced = 1, followUpAttempts = 0
        WHERE followUpAttempts >= :maxAttempts AND NOT isReduced AND ocrStatus IN ('DONE', 'NO_TEXT')
        """,
    )
    suspend fun giveUpReductions(maxAttempts: Int)

    /** The values stay as they were found. */
    @Query(
        """
        UPDATE ScanImage SET isOutdated = 0, followUpAttempts = 0
        WHERE followUpAttempts >= :maxAttempts AND isOutdated
        """,
    )
    suspend fun giveUpExtractions(maxAttempts: Int)

    @Query("UPDATE ScanImage SET isOutdated = 0, followUpAttempts = 0 WHERE id = :id")
    suspend fun markDone(id: Long)

    @Query("SELECT COUNT(*) FROM ScanImage WHERE isOutdated")
    fun observeRemaining(): Flow<Int>

    @Query("SELECT COUNT(*) FROM OcrResult")
    fun observeTotal(): Flow<Int>
}
