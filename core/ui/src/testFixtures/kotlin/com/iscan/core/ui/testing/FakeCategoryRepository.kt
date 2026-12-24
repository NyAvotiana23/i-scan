package com.iscan.core.ui.testing

import com.iscan.core.model.Category
import com.iscan.core.model.CategoryError
import com.iscan.core.model.CategoryIdentifiers
import com.iscan.core.model.CategoryRepository
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.CategorySettings
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Keeps categories in memory. Refuses what [refusal] says, and otherwise accepts everything. */
class FakeCategoryRepository(
    vararg categories: Category,
) : CategoryRepository {
    val all = MutableStateFlow(categories.toList())
    var refusal: CategoryError? = null

    override fun observeAll(): Flow<List<Category>> = all

    override fun observeForScan(): Flow<List<Category>> =
        all.map { list -> list.filterNot { it.isHidden }.sortedByDescending { it.usageCount } }

    override fun observe(id: Long): Flow<Category?> = all.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun suggestIdentifiers(name: String): CategoryIdentifiers = CategoryRules.identifiersFor(name)

    override suspend fun create(settings: CategorySettings): Outcome<Long, CategoryError> =
        unlessRefused {
            val id = all.value.maxOfOrNull { it.id }.let { (it ?: 0) + 1 }
            all.update { it + sampleCategory(id, settings.name).copy(settings = settings) }
            id
        }

    override suspend fun update(
        id: Long,
        settings: CategorySettings,
    ): Outcome<Unit, CategoryError> = unlessRefused { change(id) { it.copy(settings = settings) } }

    override suspend fun setHidden(
        id: Long,
        isHidden: Boolean,
    ): Outcome<Unit, CategoryError> = unlessRefused { change(id) { it.copy(isHidden = isHidden) } }

    override suspend fun reorder(ids: List<Long>): Outcome<Unit, CategoryError> =
        unlessRefused { all.update { list -> list.sortedBy { ids.indexOf(it.id) } } }

    override suspend fun delete(id: Long): Outcome<Unit, CategoryError> =
        unlessRefused { all.update { list -> list.filterNot { it.id == id } } }

    private fun change(
        id: Long,
        transform: (Category) -> Category,
    ) = all.update { list -> list.map { if (it.id == id) transform(it) else it } }

    private fun <T> unlessRefused(action: () -> T): Outcome<T, CategoryError> =
        refusal?.let { Outcome.Failure(it) } ?: Outcome.Success(action())
}
