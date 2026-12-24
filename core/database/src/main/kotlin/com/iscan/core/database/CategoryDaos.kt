package com.iscan.core.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

private const val SELECT_CATEGORY =
    """
    SELECT Category.*, Counter.prefix, Counter.folder, Counter.lastNumber,
        (SELECT COUNT(*) FROM Document WHERE Document.categoryId = Category.id) AS documentCount
    FROM Category JOIN Counter ON Counter.categoryId = Category.id
    """

@Dao
internal interface CategoryDao {
    @Query("$SELECT_CATEGORY ORDER BY Category.position, Category.id")
    fun observeAll(): Flow<List<CategoryRow>>

    @Query("$SELECT_CATEGORY WHERE Category.id = :id")
    fun observe(id: Long): Flow<CategoryRow?>

    @Query("$SELECT_CATEGORY WHERE Category.id = :id")
    suspend fun find(id: Long): CategoryRow?

    @Query("SELECT id FROM Category ORDER BY position, id")
    suspend fun orderedIds(): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM Category WHERE comparableName = :comparableName AND id != :exceptId)")
    suspend fun isNameTaken(
        comparableName: String,
        exceptId: Long,
    ): Boolean

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("UPDATE Category SET isHidden = :isHidden WHERE id = :id")
    suspend fun setHidden(
        id: Long,
        isHidden: Boolean,
    ): Int

    @Query("UPDATE Category SET position = :position WHERE id = :id")
    suspend fun setPosition(
        id: Long,
        position: Int,
    )

    @Query("DELETE FROM Category WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
internal interface CounterDao {
    @Insert
    suspend fun insert(counter: CounterEntity)

    @Query("UPDATE Counter SET prefix = :prefix, folder = :folder WHERE categoryId = :categoryId")
    suspend fun rename(
        categoryId: Long,
        prefix: String,
        folder: String,
    )

    @Query("SELECT EXISTS(SELECT 1 FROM Counter WHERE prefix = :prefix AND categoryId != :exceptId)")
    suspend fun isPrefixTaken(
        prefix: String,
        exceptId: Long,
    ): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM Counter WHERE folder = :folder AND categoryId != :exceptId)")
    suspend fun isFolderTaken(
        folder: String,
        exceptId: Long,
    ): Boolean

    /** Reserves the next number. Only call it in the transaction that uses the number. */
    @Transaction
    suspend fun next(categoryId: Long): Int {
        increment(categoryId)
        return lastNumber(categoryId)
    }

    @Query("UPDATE Counter SET lastNumber = lastNumber + 1 WHERE categoryId = :categoryId")
    suspend fun increment(categoryId: Long)

    @Query("SELECT lastNumber FROM Counter WHERE categoryId = :categoryId")
    suspend fun lastNumber(categoryId: Long): Int
}
