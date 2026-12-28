package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.withReadTransaction
import com.iscan.core.model.ExportContents
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportStore
import com.iscan.core.model.ExportedDocument
import com.iscan.core.model.FieldRef
import com.iscan.core.model.ImageReading
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Organization
import com.iscan.core.model.pathOf
import com.iscan.core.model.tree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/** Below the number of values that SQLite accepts in one query. */
private const val IDS_PER_QUERY = 500

/** What an export needs to know about a document before reading it. */
internal data class ExportRow(
    val id: Long,
    val categoryId: Long,
    val addedAt: Long,
    val zoneId: String,
    val organization: Organization,
    val partCount: Int,
    val imageCount: Int,
    val textBytes: Long,
    val unreadImages: Int,
)

@Dao
internal interface ExportDao {
    @Query(
        """
        SELECT Document.id, Document.categoryId, Document.addedAt, Document.zoneId, Category.organization,
            COALESCE(MAX(Part.position), 0) AS partCount,
            COUNT(ScanImage.id) AS imageCount,
            COALESCE(SUM(LENGTH(CAST(OcrResult.text AS BLOB))), 0) AS textBytes,
            COALESCE(SUM(ScanImage.ocrStatus IN ('PENDING', 'RUNNING')), 0) AS unreadImages
        FROM Document
        JOIN Category ON Category.id = Document.categoryId
        LEFT JOIN Part ON Part.documentId = Document.id
        LEFT JOIN ScanImage ON ScanImage.partId = Part.id
        LEFT JOIN OcrResult ON OcrResult.imageId = ScanImage.id
        GROUP BY Document.id
        ORDER BY Category.position, Category.id, Document.number
        """,
    )
    fun observeAll(): Flow<List<ExportRow>>

    @Query(
        """
        SELECT DISTINCT field FROM Correction
        WHERE documentId IN (:documentIds) AND content IS NOT NULL AND NOT isRemoved
            AND field NOT IN ('$TEXT_FIELD', '$LABEL_FIELD')
        """,
    )
    suspend fun manualFields(documentIds: List<Long>): List<String>
}

internal class RoomExportStore
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val rules: RulesProvider,
        private val images: ImageStore,
    ) : ExportStore {
        // The day of a document depends on its own time zone, which SQLite does not know: it is compared here.
        override fun observeContents(scope: ExportScope): Flow<ExportContents> =
            database
                .exports()
                .observeAll()
                .map { rows -> rows.filter { it.isIn(scope) }.toContents() }
                .distinctUntilChanged()

        override suspend fun imageBytes(documentIds: List<Long>): Long =
            withContext(Dispatchers.IO) {
                documentIds.chunked(IDS_PER_QUERY).sumOf { ids ->
                    database.images().fileNamesOf(ids).sumOf { images.imageFile(it).length() }
                }
            }

        override suspend fun manualFields(documentIds: List<Long>): Set<FieldRef> =
            documentIds
                .chunked(IDS_PER_QUERY)
                .flatMap { database.exports().manualFields(it) }
                .map(::fieldRefOf)
                .toSet()

        override fun documents(documentIds: List<Long>): Flow<ExportedDocument> =
            flow { documentIds.forEach { emit(load(it)) } }

        private suspend fun load(id: Long): ExportedDocument {
            val current = rules.current()
            return database.withReadTransaction {
                val snapshot = checkNotNull(database.loadContent(id)) { "Document $id no longer exists" }
                val category = checkNotNull(database.categories().find(snapshot.document.categoryId)).toModel()
                ExportedDocument(
                    document = DocumentWithParts(snapshot.document, snapshot.parts).toModel(category, images),
                    content = snapshot.toModel(current),
                    readings = snapshot.results.mapValues { (imageId, result) -> readingOf(imageId, result) },
                    labelCorrectedAt = snapshot.label?.let { Instant.ofEpochMilli(it.state.modifiedAt) },
                    tags = tagsOf(id),
                )
            }
        }

        private suspend fun tagsOf(documentId: Long): List<String> {
            val assigned = database.tags().tagIdsOf(documentId).toSet()
            val all = database.tags().all().map { it.toModel() }
            return all
                .tree()
                .map { it.tag }
                .filter { it.id in assigned }
                .map(all::pathOf)
        }

        private suspend fun readingOf(
            imageId: Long,
            result: OcrResultEntity,
        ) = ImageReading(
            engine = result.engine,
            readAt = Instant.ofEpochMilli(result.readAt),
            lines = database.reading().lines(imageId).map { it.toModel() },
        )
    }

private fun ExportRow.isIn(scope: ExportScope): Boolean =
    when (scope) {
        ExportScope.All -> true
        is ExportScope.Categories -> categoryId in scope.ids
        is ExportScope.Selection -> id in scope.documentIds
        is ExportScope.Period -> dateOf(addedAt, zoneId).toLocalDate().isIn(scope.from, scope.to)
    }

private fun LocalDate.isIn(
    from: LocalDate?,
    to: LocalDate?,
): Boolean = (from == null || this >= from) && (to == null || this <= to)

private fun List<ExportRow>.toContents() =
    ExportContents(
        documentIds = map { it.id },
        categoryIds = map { it.categoryId }.toSet(),
        unreadCount = count { it.unreadImages > 0 },
        maxFaces = filter { it.organization == Organization.FACES }.maxOfOrNull { it.partCount } ?: 0,
        imageCount = sumOf { it.imageCount },
        textBytes = sumOf { it.textBytes },
    )
