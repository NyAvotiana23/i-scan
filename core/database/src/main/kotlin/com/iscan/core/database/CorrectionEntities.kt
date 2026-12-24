package com.iscan.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * One thing decided by the user: a text, a label, or a value added, changed or removed.
 *
 * Nothing automatic writes here, which is what protects the corrections. What a rule finds is compared with these
 * rows when it is shown, see [mergeValues].
 */
internal data class CorrectionState(
    val documentId: Long,
    /** Page the value belongs to; null in faces, where it belongs to the document. */
    val partId: Long? = null,
    /** Face or page the value was read on, when known. */
    val sourcePartId: Long? = null,
    /** Only for [TEXT_FIELD]. */
    val imageId: Long? = null,
    /** See [storageKey]; also [TEXT_FIELD] or [LABEL_FIELD]. */
    val field: String,
    /** Automatic value replaced or removed. */
    val originalRaw: String? = null,
    val originalKey: String? = null,
    /** Manual value; null when an automatic value was simply removed. */
    @ColumnInfo(name = "content") val value: String? = null,
    val valueKey: String? = null,
    /** The row stays after a removal: it keeps the value from coming back. */
    val isRemoved: Boolean = false,
    val needsReview: Boolean = false,
    /** Milliseconds since 1970, in UTC. */
    val modifiedAt: Long,
)

@Entity(
    tableName = "Correction",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PartEntity::class,
            parentColumns = ["id"],
            childColumns = ["partId"],
            onDelete = ForeignKey.CASCADE,
        ),
        // In faces, a value outlives the face it was read on.
        ForeignKey(
            entity = PartEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourcePartId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = ScanImageEntity::class,
            parentColumns = ["id"],
            childColumns = ["imageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("documentId"), Index("partId"), Index("sourcePartId"), Index("imageId")],
)
internal data class CorrectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @Embedded val state: CorrectionState,
)

/** State of a correction before each change, to cancel it. */
@Entity(
    tableName = "CorrectionHistory",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["ownerId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("ownerId")],
)
internal data class CorrectionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The document. */
    val ownerId: Long,
    /** Shared by the changes made at once, such as every value of a renamed field: they are cancelled together. */
    val actionId: String,
    /** No foreign key: the correction may have been deleted, and cancelling brings it back. */
    val correctionId: Long,
    /** Null when the change created the correction. */
    @Embedded(prefix = "old_") val before: CorrectionState?,
)

/** Text being typed. */
@Entity(
    tableName = "Draft",
    primaryKeys = ["documentId", "element"],
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class DraftEntity(
    val documentId: Long,
    val element: String,
    val content: String,
)
