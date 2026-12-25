package com.iscan.core.database

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Transaction
import com.iscan.core.model.ExportContent
import kotlinx.coroutines.flow.Flow

/** Row of the prompt shipped with the application, see [ProvidedPrompt]. */
internal const val PROVIDED_PROMPT_ID = 1L

@Entity(tableName = "Prompt", indices = [Index("comparableName", unique = true)])
internal data class PromptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** The name without case or accents, which must be unique. */
    val comparableName: String,
    /** Null for the provided prompt until the user changes it: it then follows the updates of the application. */
    val text: String?,
    /** Prompt of the categories that have none. The provided one replaces it when no prompt is marked. */
    @ColumnInfo(defaultValue = "0") val isGeneral: Boolean = false,
)

/** Prompt selected in advance for the documents of a category. */
@Entity(
    tableName = "CategoryPrompt",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = PromptEntity::class,
            parentColumns = ["id"],
            childColumns = ["promptId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("promptId")],
)
internal data class CategoryPromptEntity(
    @PrimaryKey val categoryId: Long,
    val promptId: Long,
)

@Entity(
    tableName = "ExportPreset",
    foreignKeys = [
        ForeignKey(
            entity = PromptEntity::class,
            parentColumns = ["id"],
            childColumns = ["promptId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("comparableName", unique = true), Index("promptId")],
)
internal data class ExportPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val comparableName: String,
    val content: ExportContent,
    /** Without it, an export with no category left would become an export of everything. */
    val hasAllCategories: Boolean,
    /** In the text form of the columns; null for the default ones. */
    val columns: String?,
    val documentsPerLot: Int?,
    val promptId: Long?,
)

@Entity(
    tableName = "PresetCategory",
    primaryKeys = ["presetId", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = ExportPresetEntity::class,
            parentColumns = ["id"],
            childColumns = ["presetId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("categoryId")],
)
internal data class PresetCategoryEntity(
    val presetId: Long,
    val categoryId: Long,
)

internal data class PresetWithCategories(
    @Embedded val preset: ExportPresetEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["presetId"])
    val categories: List<PresetCategoryEntity>,
)

@Dao
internal interface PromptDao {
    @Query("SELECT * FROM Prompt ORDER BY id != $PROVIDED_PROMPT_ID, comparableName")
    fun observeAll(): Flow<List<PromptEntity>>

    @Query("SELECT * FROM CategoryPrompt")
    fun observeByCategory(): Flow<List<CategoryPromptEntity>>

    @Query("SELECT * FROM Prompt WHERE id = :id")
    suspend fun find(id: Long): PromptEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM Prompt WHERE comparableName = :comparableName AND id != :exceptId)")
    suspend fun isNameTaken(
        comparableName: String,
        exceptId: Long,
    ): Boolean

    @Insert
    suspend fun insert(prompt: PromptEntity): Long

    @Query("UPDATE Prompt SET name = :name, comparableName = :comparableName, text = :text WHERE id = :id")
    suspend fun update(
        id: Long,
        name: String,
        comparableName: String,
        text: String?,
    )

    @Query("DELETE FROM Prompt WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE Prompt SET isGeneral = (id = :id)")
    suspend fun setGeneral(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setForCategory(choice: CategoryPromptEntity)

    @Query("DELETE FROM CategoryPrompt WHERE categoryId = :categoryId")
    suspend fun forgetCategory(categoryId: Long)
}

@Dao
internal interface ExportPresetDao {
    @Transaction
    @Query("SELECT * FROM ExportPreset ORDER BY comparableName")
    fun observeAll(): Flow<List<PresetWithCategories>>

    @Query("SELECT EXISTS(SELECT 1 FROM ExportPreset WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM ExportPreset WHERE comparableName = :comparableName AND id != :exceptId)")
    suspend fun isNameTaken(
        comparableName: String,
        exceptId: Long,
    ): Boolean

    @Insert
    suspend fun insert(preset: ExportPresetEntity): Long

    @Insert
    suspend fun insert(categories: List<PresetCategoryEntity>)

    @Query("UPDATE ExportPreset SET name = :name, comparableName = :comparableName WHERE id = :id")
    suspend fun rename(
        id: Long,
        name: String,
        comparableName: String,
    )

    @Query("DELETE FROM ExportPreset WHERE id = :id")
    suspend fun delete(id: Long)
}
