package com.iscan.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.SearchScope

/** What the engine read on an image. Corrections are saved elsewhere: see [CorrectionEntity]. */
@Entity(
    tableName = "OcrResult",
    foreignKeys = [
        ForeignKey(
            entity = ScanImageEntity::class,
            parentColumns = ["id"],
            childColumns = ["imageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class OcrResultEntity(
    @PrimaryKey val imageId: Long,
    val text: String,
    val engine: String,
    /** Milliseconds since 1970, in UTC. */
    val readAt: Long,
)

@Entity(
    tableName = "OcrLine",
    primaryKeys = ["imageId", "block", "line"],
    foreignKeys = [
        ForeignKey(
            entity = OcrResultEntity::class,
            parentColumns = ["imageId"],
            childColumns = ["imageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class OcrLineEntity(
    val imageId: Long,
    val block: Int,
    val line: Int,
    val text: String,
    val confidence: Float?,
    @Embedded val box: RelativeBox,
)

@Entity(
    tableName = "DetectedCode",
    foreignKeys = [
        ForeignKey(
            entity = ScanImageEntity::class,
            parentColumns = ["id"],
            childColumns = ["imageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("imageId")],
)
internal data class DetectedCodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val imageId: Long,
    val format: String,
    val content: String,
)

/** A value found by the rules. Each new reading replaces them all, in every field, used by the category or not. */
@Entity(
    tableName = "ExtractedField",
    foreignKeys = [
        ForeignKey(
            entity = ScanImageEntity::class,
            parentColumns = ["id"],
            childColumns = ["imageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("imageId")],
)
internal data class ExtractedFieldEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val imageId: Long,
    /** See [storageKey]. */
    val field: String,
    /** The value as read. */
    val raw: String,
    /** Compares two spellings of the same value. */
    val valueKey: String,
    /** Found in the corrected text. Values of the original text are kept beside, for the exports. */
    val isFromCorrection: Boolean,
)

/**
 * Text to search: one row per scope for a document, or for each page in pages, so that a book is not indexed as a
 * whole.
 */
@Entity(
    tableName = "SearchEntry",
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
    ],
    indices = [Index("documentId"), Index("partId")],
)
internal data class SearchEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val partId: Long?,
    /** In the form of [searchable]. */
    val content: String,
    @ColumnInfo(defaultValue = "EVERYTHING") val scope: SearchScope = SearchScope.EVERYTHING,
)
