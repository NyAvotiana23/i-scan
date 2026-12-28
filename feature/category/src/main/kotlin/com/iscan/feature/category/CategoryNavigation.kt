package com.iscan.feature.category

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object CategoryListRoute

/** [categoryId] is null to create a category. It is read back from the saved state by [CategoryEditViewModel]. */
@Serializable
data class CategoryEditRoute(
    val categoryId: Long? = null,
)

/** « Libellés » */
@Serializable
data object TagListRoute

fun NavGraphBuilder.tagListScreen(onBack: () -> Unit) {
    composable<TagListRoute> { TagListScreen(onBack) }
}

fun NavGraphBuilder.categoryListScreen(
    onBack: () -> Unit,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
) {
    composable<CategoryListRoute> { CategoryListScreen(onBack, onCategory, onNewCategory) }
}

fun NavGraphBuilder.categoryEditScreen(onBack: () -> Unit) {
    composable<CategoryEditRoute> { CategoryEditScreen(onBack) }
}
