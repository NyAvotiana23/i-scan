package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import com.iscan.core.model.Folder
import kotlinx.coroutines.flow.Flow

/** Deleting a folder deletes the folders inside it. */
@Entity(
    tableName = "Folder",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("parentId")],
)
internal data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val parentId: Long?,
)

/** Kept apart from the documents: the folder of a document is the choice of the user, not part of it. */
@Entity(
    tableName = "DocumentFolder",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("folderId")],
)
internal data class DocumentFolderEntity(
    @PrimaryKey val documentId: Long,
    val folderId: Long,
)

@Dao
internal interface FolderDao {
    @Query("SELECT * FROM Folder ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT COUNT(*) FROM Folder WHERE id = :id")
    suspend fun count(id: Long): Int

    @Insert
    suspend fun insert(folder: FolderEntity): Long

    @Query("UPDATE Folder SET name = :name WHERE id = :id")
    suspend fun rename(
        id: Long,
        name: String,
    ): Int

    @Query("DELETE FROM Folder WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("SELECT * FROM DocumentFolder")
    fun observePlaces(): Flow<List<DocumentFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun place(places: List<DocumentFolderEntity>)

    @Query("DELETE FROM DocumentFolder WHERE documentId IN (:documentIds)")
    suspend fun takeOut(documentIds: Collection<Long>)
}

internal fun FolderEntity.toModel() = Folder(id, name, parentId)
