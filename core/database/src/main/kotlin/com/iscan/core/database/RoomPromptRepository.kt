package com.iscan.core.database

import android.content.Context
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.Outcome
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptDefaults
import com.iscan.core.model.PromptError
import com.iscan.core.model.PromptRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Identifier that no saved prompt has. */
private const val NEW_PROMPT = 0L

internal class RoomPromptRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        @ApplicationContext context: Context,
    ) : PromptRepository {
        private val dao = database.prompts()
        private val originalText by lazy { context.resources.defaultResearchPrompt() }

        override val prompts: Flow<List<Prompt>> =
            dao.observeAll().map { all -> all.map { it.toModel() } }.distinctUntilChanged()

        override val defaults: Flow<PromptDefaults> =
            combine(dao.observeAll(), dao.observeByCategory()) { all, byCategory ->
                PromptDefaults(
                    generalId = all.firstOrNull { it.isGeneral }?.id ?: PROVIDED_PROMPT_ID,
                    byCategory = byCategory.associate { it.categoryId to it.promptId },
                )
            }.distinctUntilChanged()

        override suspend fun create(
            name: String,
            text: String,
        ): Outcome<Long, PromptError> =
            write {
                check(NEW_PROMPT, name, text) {
                    dao.insert(
                        PromptEntity(
                            name = name.trim(),
                            comparableName = CategoryRules.comparableName(name),
                            text = text,
                        ),
                    )
                }
            }

        override suspend fun update(
            id: Long,
            name: String,
            text: String,
        ): Outcome<Unit, PromptError> =
            change(id) {
                check(id, name, text) {
                    val isOriginal = id == PROVIDED_PROMPT_ID && text == originalText
                    dao.update(
                        id = id,
                        name = name.trim(),
                        comparableName = CategoryRules.comparableName(name),
                        text = text.takeUnless { isOriginal },
                    )
                }
            }

        override suspend fun delete(id: Long): Outcome<Unit, PromptError> =
            change(id) {
                if (id == PROVIDED_PROMPT_ID) {
                    Outcome.Failure(PromptError.BUILT_IN)
                } else {
                    Outcome.Success(dao.delete(id))
                }
            }

        override suspend fun setGeneral(id: Long): Outcome<Unit, PromptError> =
            change(id) { Outcome.Success(dao.setGeneral(id)) }

        override suspend fun setForCategory(
            categoryId: Long,
            promptId: Long?,
        ): Outcome<Unit, PromptError> =
            if (promptId == null) {
                write { Outcome.Success(dao.forgetCategory(categoryId)) }
            } else {
                change(promptId) {
                    if (database.categories().find(categoryId) == null) {
                        Outcome.Failure(PromptError.NOT_FOUND)
                    } else {
                        Outcome.Success(dao.setForCategory(CategoryPromptEntity(categoryId, promptId)))
                    }
                }
            }

        private suspend fun <T> check(
            id: Long,
            name: String,
            text: String,
            save: suspend () -> T,
        ): Outcome<T, PromptError> =
            when {
                name.isBlank() -> Outcome.Failure(PromptError.NAME_BLANK)
                text.isBlank() -> Outcome.Failure(PromptError.TEXT_BLANK)
                dao.isNameTaken(CategoryRules.comparableName(name), id) -> Outcome.Failure(PromptError.NAME_TAKEN)
                else -> Outcome.Success(save())
            }

        /** Runs [block] if the prompt [id] exists. */
        private suspend fun change(
            id: Long,
            block: suspend () -> Outcome<Unit, PromptError>,
        ): Outcome<Unit, PromptError> =
            write { if (dao.find(id) == null) Outcome.Failure(PromptError.NOT_FOUND) else block() }

        private suspend fun <T> write(block: suspend () -> Outcome<T, PromptError>): Outcome<T, PromptError> =
            database.writeSafely({ PromptError.NOT_SAVED }, block)

        private fun PromptEntity.toModel() =
            Prompt(
                id = id,
                name = name,
                text = text ?: originalText,
                originalText = originalText.takeIf { id == PROVIDED_PROMPT_ID },
            )
    }
