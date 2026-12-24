package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

/** Categories, provided and personal alike. */
interface CategoryRepository {
    /** Emits every category, hidden ones included, in the order chosen by the user. */
    fun observeAll(): Flow<List<Category>>

    /** Emits the visible categories for the scan panel, most used first. */
    fun observeForScan(): Flow<List<Category>>

    /** Emits one category, then null once it no longer exists. */
    fun observe(id: Long): Flow<Category?>

    /** Proposes a prefix and a folder for [name] that no category uses or has used. */
    suspend fun suggestIdentifiers(name: String): CategoryIdentifiers

    /** Creates a category at the end of the list and returns its identifier. */
    suspend fun create(settings: CategorySettings): Outcome<Long, CategoryError>

    /** Replaces the settings of a category, or refuses them as a whole. */
    suspend fun update(
        id: Long,
        settings: CategorySettings,
    ): Outcome<Unit, CategoryError>

    /** Shows or hides a category in the scan panel. */
    suspend fun setHidden(
        id: Long,
        isHidden: Boolean,
    ): Outcome<Unit, CategoryError>

    /** Saves the order of the categories; those missing from [ids] keep their order, at the end. */
    suspend fun reorder(ids: List<Long>): Outcome<Unit, CategoryError>

    /** Deletes an empty personal category; its prefix and folder stay reserved. */
    suspend fun delete(id: Long): Outcome<Unit, CategoryError>
}
