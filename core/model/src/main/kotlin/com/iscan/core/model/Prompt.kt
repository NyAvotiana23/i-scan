package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

data class Prompt(
    val id: Long,
    val name: String,
    val text: String,
    /** Text shipped with the application, for « Rétablir l'original ». Null for a prompt of the user. */
    val originalText: String? = null,
) {
    /** The provided prompt can be changed but not deleted. */
    val isBuiltIn: Boolean
        get() = originalText != null
}

/** Prompts selected in advance for an export. */
data class PromptDefaults(
    val generalId: Long,
    /** Prompt by category. The others use the general one. */
    val byCategory: Map<Long, Long> = emptyMap(),
) {
    /** Returns the prompt of an export: a category only counts when it is alone. */
    fun promptFor(categoryIds: Set<Long>): Long = categoryIds.singleOrNull()?.let { byCategory[it] } ?: generalId
}

/** Why a change to a prompt was refused. */
enum class PromptError {
    NOT_FOUND,
    NAME_BLANK,

    /** Names are compared without case or accents. */
    NAME_TAKEN,
    TEXT_BLANK,
    BUILT_IN,
    NOT_SAVED,
}

interface PromptRepository {
    /** Emits the provided prompt first, then the others by name. */
    val prompts: Flow<List<Prompt>>

    val defaults: Flow<PromptDefaults>

    suspend fun create(
        name: String,
        text: String,
    ): Outcome<Long, PromptError>

    suspend fun update(
        id: Long,
        name: String,
        text: String,
    ): Outcome<Unit, PromptError>

    /** Deletes a prompt of the user. Where it was the default one, the provided or general prompt takes over. */
    suspend fun delete(id: Long): Outcome<Unit, PromptError>

    suspend fun setGeneral(id: Long): Outcome<Unit, PromptError>

    /** Chooses the prompt of a category, or null for the general one. */
    suspend fun setForCategory(
        categoryId: Long,
        promptId: Long?,
    ): Outcome<Unit, PromptError>
}
