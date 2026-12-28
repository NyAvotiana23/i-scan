package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.Tag
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "Tag",
    foreignKeys = [
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("comparableName", unique = true), Index("parentId")],
)
internal data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** The name without case or accents, which must be unique. */
    val comparableName: String,
    val parentId: Long?,
)

@Entity(
    tableName = "DocumentTag",
    primaryKeys = ["documentId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
internal data class DocumentTagEntity(
    val documentId: Long,
    val tagId: Long,
)

@Dao
internal interface TagDao {
    @Query("SELECT * FROM Tag ORDER BY comparableName")
    fun observeAll(): Flow<List<TagEntity>>

    @Query("SELECT * FROM Tag ORDER BY comparableName")
    suspend fun all(): List<TagEntity>

    @Insert
    suspend fun insert(tag: TagEntity): Long

    @Update
    suspend fun update(tag: TagEntity)

    @Query("UPDATE Tag SET parentId = :newParentId WHERE parentId = :parentId")
    suspend fun moveChildren(
        parentId: Long,
        newParentId: Long?,
    )

    @Query("DELETE FROM Tag WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM DocumentTag")
    fun observeAssignments(): Flow<List<DocumentTagEntity>>

    @Query("SELECT tagId FROM DocumentTag WHERE documentId = :documentId")
    suspend fun tagIdsOf(documentId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun assign(assignments: List<DocumentTagEntity>)

    @Query("DELETE FROM DocumentTag WHERE tagId = :tagId AND documentId IN (:documentIds)")
    suspend fun unassign(
        tagId: Long,
        documentIds: Collection<Long>,
    )
}

internal fun TagEntity.toModel() = Tag(id, name, parentId)

internal fun Tag.toEntity() = TagEntity(id, name.trim(), CategoryRules.comparableName(name), parentId)
