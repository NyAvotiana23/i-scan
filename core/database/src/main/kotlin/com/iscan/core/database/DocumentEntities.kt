package com.iscan.core.database

import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Relation
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.OcrStatus

@Entity(
    tableName = "Document",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("categoryId", "number", unique = true)],
)
internal data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long,
    val number: Int,
    val label: String?,
    /** Milliseconds since 1970, in UTC. */
    val addedAt: Long,
    /** Time zone of the phone at that moment: the date in the name must not change when travelling. */
    val zoneId: String,
    val source: DocumentSource,
)

@Entity(
    tableName = "Part",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("documentId", "position")],
)
internal data class PartEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val position: Int,
)

@Entity(
    tableName = "ScanImage",
    foreignKeys = [
        ForeignKey(
            entity = PartEntity::class,
            parentColumns = ["id"],
            childColumns = ["partId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("partId", "position"), Index("fileName", unique = true)],
)
internal data class ScanImageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val partId: Long,
    val position: Int,
    val fileName: String,
    val widthPx: Int,
    val heightPx: Int,
    val source: DocumentSource,
    val ocrStatus: OcrStatus = OcrStatus.PENDING,
)

internal data class DocumentWithParts(
    @Embedded val document: DocumentEntity,
    @Relation(entity = PartEntity::class, parentColumns = ["id"], entityColumns = ["documentId"])
    val parts: List<PartWithImages>,
)

internal data class PartWithImages(
    @Embedded val part: PartEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["partId"])
    val images: List<ScanImageEntity>,
)

internal data class DocumentSummaryRow(
    val id: Long,
    val categoryId: Long,
    val prefix: String,
    val number: Int,
    val label: String?,
    val addedAt: Long,
    val zoneId: String,
    val partCount: Int,
    val firstFile: String?,
    /** Distinct statuses of the images, separated by commas. */
    val statuses: String?,
)

internal data class DocumentReferenceRow(
    val id: Long,
    val prefix: String,
    val number: Int,
)
