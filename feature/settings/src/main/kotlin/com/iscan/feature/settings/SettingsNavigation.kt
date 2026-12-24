package com.iscan.feature.settings

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

@Serializable
internal data object FieldListRoute

/** [type] is the constant name of a `FieldType`. It is read back by [FieldCategoriesViewModel]. */
@Serializable
internal data class BuiltInFieldRoute(
    val type: String,
)

/** [fieldId] is null to create a field. It is read back from the saved state by the view models. */
@Serializable
internal data class CustomFieldRoute(
    val fieldId: Long? = null,
)

/** The settings and every screen that is only reached from them. */
fun NavGraphBuilder.settingsScreens(
    navController: NavController,
    onCategories: () -> Unit,
) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<SettingsRoute> {
        SettingsScreen(back, onCategories, onFields = { navController.navigate(FieldListRoute) })
    }
    composable<FieldListRoute> {
        FieldListScreen(
            onBack = back,
            onBuiltIn = { navController.navigate(BuiltInFieldRoute(it.name)) },
            onCustom = { navController.navigate(CustomFieldRoute(it)) },
            onNew = { navController.navigate(CustomFieldRoute()) },
        )
    }
    composable<BuiltInFieldRoute> { BuiltInFieldScreen(back) }
    composable<CustomFieldRoute> { CustomFieldScreen(back) }
}
