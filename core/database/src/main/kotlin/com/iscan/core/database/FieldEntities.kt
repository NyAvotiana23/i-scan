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
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import kotlinx.coroutines.flow.Flow

/** Corrected text of an image. */
internal const val TEXT_FIELD = "TEXT"

/** Label typed for a document in pages. */
internal const val LABEL_FIELD = "LABEL"

private const val COMPANY = "COMPANY"
private const val CUSTOM_PREFIX = "CUSTOM:"
private const val FREE_PREFIX = "FREE:"
private const val KEYWORD_SEPARATOR = "\n"

/** Name of a field in the database. */
internal fun FieldRef.storageKey(): String =
    when (this) {
        FieldRef.Company -> COMPANY
        is FieldRef.BuiltIn -> type.name
        is FieldRef.Custom -> "$CUSTOM_PREFIX$fieldId"
        is FieldRef.Free -> "$FREE_PREFIX$name"
    }

internal fun fieldRefOf(storageKey: String): FieldRef =
    when {
        storageKey == COMPANY -> FieldRef.Company
        storageKey.startsWith(CUSTOM_PREFIX) -> FieldRef.Custom(storageKey.removePrefix(CUSTOM_PREFIX).toLong())
        storageKey.startsWith(FREE_PREFIX) -> FieldRef.Free(storageKey.removePrefix(FREE_PREFIX))
        else -> FieldRef.BuiltIn(FieldType.valueOf(storageKey))
    }

internal enum class DefinitionKind { KEYWORDS, EXPRESSION }

@Entity(
    tableName = "CustomField",
    indices = [Index("comparableName", unique = true), Index("exportKey", unique = true)],
)
internal data class CustomFieldEntity(
    // Never reused: a value of a deleted field must not appear in a new one.
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val comparableName: String,
    val exportKey: String,
    val kind: DefinitionKind,
    /** The expression, or one keyword per line. */
    val definition: String,
)

/** A field turned off for a category. */
@Entity(
    tableName = "DisabledField",
    primaryKeys = ["categoryId", "field"],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class DisabledFieldEntity(
    val categoryId: Long,
    /** See [storageKey]. */
    val field: String,
)

@Dao
internal interface FieldDao {
    @Query("SELECT * FROM CustomField ORDER BY comparableName")
    fun observeAll(): Flow<List<CustomFieldEntity>>

    @Query("SELECT * FROM CustomField ORDER BY comparableName")
    suspend fun all(): List<CustomFieldEntity>

    @Insert
    suspend fun insert(field: CustomFieldEntity): Long

    @Update
    suspend fun update(field: CustomFieldEntity)

    @Query("DELETE FROM CustomField WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT field FROM DisabledField WHERE categoryId = :categoryId")
    fun observeDisabled(categoryId: Long): Flow<List<String>>

    @Query("SELECT field FROM DisabledField WHERE categoryId = :categoryId")
    suspend fun disabled(categoryId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun disable(field: DisabledFieldEntity)

    @Query("DELETE FROM DisabledField WHERE categoryId = :categoryId AND field = :field")
    suspend fun enable(
        categoryId: Long,
        field: String,
    )

    @Query("DELETE FROM DisabledField WHERE field = :field")
    suspend fun forget(field: String)
}

internal fun CustomFieldEntity.toModel() =
    CustomField(
        id = id,
        name = name,
        key = exportKey,
        definition =
            when (kind) {
                DefinitionKind.KEYWORDS -> CustomFieldDefinition.Keywords(definition.split(KEYWORD_SEPARATOR))
                DefinitionKind.EXPRESSION -> CustomFieldDefinition.Expression(definition)
            },
    )

internal val CustomFieldDefinition.kind: DefinitionKind
    get() =
        when (this) {
            is CustomFieldDefinition.Keywords -> DefinitionKind.KEYWORDS
            is CustomFieldDefinition.Expression -> DefinitionKind.EXPRESSION
        }

internal fun CustomFieldDefinition.toStorage(): String =
    when (this) {
        is CustomFieldDefinition.Keywords -> {
            keywords
                .flatMap { it.lines() }
                .map(String::trim)
                .filter(String::isNotEmpty)
                .joinToString(KEYWORD_SEPARATOR)
        }

        is CustomFieldDefinition.Expression -> {
            pattern
        }
    }
