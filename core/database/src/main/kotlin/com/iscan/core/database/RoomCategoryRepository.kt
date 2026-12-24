package com.iscan.core.database

import com.iscan.core.model.BatchChange
import com.iscan.core.model.Category
import com.iscan.core.model.CategoryError
import com.iscan.core.model.CategoryIdentifiers
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.ImageStore
import com.iscan.core.model.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Identifier that no saved category has. */
private const val NEW_CATEGORY = 0L

/** Used for a name without any Latin letter or digit, which would give an empty prefix. */
private val FALLBACK_IDENTIFIERS = CategoryIdentifiers(prefix = "categorie", folder = "categories")

internal class RoomCategoryRepository
    @Inject
    constructor(
        private val database: IScanDatabase,
        private val store: ImageStore,
    ) : CategoryRepository {
        private val categories = database.categories()
        private val counters = database.counters()

        override fun observeAll(): Flow<List<Category>> =
            categories
                .observeAll()
                .map { rows ->
                    rows.map { it.toModel() }
                }.distinctUntilChanged()
                .flowOn(Dispatchers.Default)

        override fun observeForScan(): Flow<List<Category>> =
            observeAll().map { all ->
                // The sort is stable: categories used equally keep the order chosen by the user.
                all.filterNot { it.isHidden }.sortedByDescending { it.usageCount }
            }

        override fun observe(id: Long): Flow<Category?> =
            categories.observe(id).map { it?.toModel() }.distinctUntilChanged()

        override suspend fun suggestIdentifiers(name: String): CategoryIdentifiers {
            val base = CategoryRules.identifiersFor(name).takeIf { it.prefix.isNotEmpty() } ?: FALLBACK_IDENTIFIERS
            return CategoryIdentifiers(
                prefix = firstFree(base.prefix) { counters.isPrefixTaken(it, NEW_CATEGORY) },
                folder = firstFree(base.folder) { counters.isFolderTaken(it, NEW_CATEGORY) },
            )
        }

        override suspend fun create(settings: CategorySettings): Outcome<Long, CategoryError> =
            database.writeSafely(CategoryError::Storage) {
                val error = CategoryRules.validate(settings) ?: database.findConflict(settings, NEW_CATEGORY)
                if (error != null) return@writeSafely Outcome.Failure(error)
                val id = categories.insert(settings.toEntity(position = categories.orderedIds().size + 1))
                counters.insert(CounterEntity(id, settings.prefix, settings.folder))
                Outcome.Success(id)
            }

        override suspend fun update(
            id: Long,
            settings: CategorySettings,
        ): Outcome<Unit, CategoryError> =
            database.writeSafely(CategoryError::Storage) {
                val current = categories.find(id) ?: return@writeSafely Outcome.Failure(CategoryError.NotFound)
                val error =
                    CategoryRules.validate(settings)
                        ?: database.findConflict(settings, id)
                        ?: database.findBlockingDocuments(current.toModel(), settings)
                if (error != null) return@writeSafely Outcome.Failure(error)
                val saved = current.category
                categories.update(
                    settings
                        .toEntity(saved.position, saved.isBuiltIn)
                        .copy(id = id, isHidden = saved.isHidden),
                )
                counters.rename(id, settings.prefix, settings.folder)
                Outcome.Success(Unit)
            }

        override suspend fun setHidden(
            id: Long,
            isHidden: Boolean,
        ): Outcome<Unit, CategoryError> =
            database.writeSafely(CategoryError::Storage) {
                if (categories.setHidden(id, isHidden) > 0) {
                    Outcome.Success(Unit)
                } else {
                    Outcome.Failure(CategoryError.NotFound)
                }
            }

        override suspend fun reorder(ids: List<Long>): Outcome<Unit, CategoryError> =
            database.writeSafely(CategoryError::Storage) {
                val current = categories.orderedIds()
                val requested = ids.distinct().filter { it in current }
                (requested + (current - requested.toSet())).forEachIndexed { index, id ->
                    categories.setPosition(id, index + 1)
                }
                Outcome.Success(Unit)
            }

        override suspend fun delete(id: Long): Outcome<Unit, CategoryError> =
            database.writeSafely(CategoryError::Storage) {
                val current = categories.find(id)
                val error =
                    when {
                        current == null -> CategoryError.NotFound
                        current.category.isBuiltIn -> CategoryError.BuiltIn
                        current.documentCount > 0 -> CategoryError.NotEmpty(current.documentCount)
                        store.hasScanFor(id) -> CategoryError.PendingScans
                        else -> null
                    }
                if (error != null) return@writeSafely Outcome.Failure(error)
                categories.delete(id)
                Outcome.Success(Unit)
            }
    }

private suspend fun ImageStore.hasScanFor(categoryId: Long): Boolean =
    stagedBatches().any { (it.batch?.change as? BatchChange.NewDocument)?.categoryId == categoryId }

private suspend fun firstFree(
    base: String,
    isTaken: suspend (String) -> Boolean,
): String {
    var candidate = base
    var suffix = 2
    while (isTaken(candidate)) candidate = CategoryRules.limited(base, "-${suffix++}")
    return candidate
}

private suspend fun IScanDatabase.findConflict(
    settings: CategorySettings,
    id: Long,
): CategoryError? =
    when {
        categories().isNameTaken(CategoryRules.comparableName(settings.name), id) -> CategoryError.NameTaken
        counters().isPrefixTaken(settings.prefix, id) -> CategoryError.PrefixTaken
        counters().isFolderTaken(settings.folder, id) -> CategoryError.FolderTaken
        else -> null
    }

/** Finds what the documents of the category, present or deleted, forbid to change. */
private suspend fun IScanDatabase.findBlockingDocuments(
    current: Category,
    settings: CategorySettings,
): CategoryError? {
    val old = current.settings
    val hasNewIdentity =
        settings.organization != old.organization || settings.prefix != old.prefix || settings.folder != old.folder
    if (hasNewIdentity && current.isIdentityFrozen) return CategoryError.IdentityFrozen
    return faceLimitExceeded(settings, documents().idsIn(current.id))
        ?.let { CategoryError.FaceLimitExceeded(settings.maxFaces, it) }
}
