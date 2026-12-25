package com.iscan.feature.settings

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data object SettingsRoute

@Serializable
internal data object FieldListRoute

@Serializable
internal data object LicensesRoute

@Serializable
internal data object BackupRoute

/** [type] is the constant name of a `FieldType`. It is read back by [FieldCategoriesViewModel]. */
@Serializable
internal data class BuiltInFieldRoute(
    val type: String,
)

/** [fieldId] is null to create a field. It is read back from the saved state by the view models. */
@Serializable
data class CustomFieldRoute(
    val fieldId: Long? = null,
)

/** Screens of other modules opened from the settings. */
class SettingsLinks(
    val onCategories: () -> Unit,
    val onPrompts: () -> Unit,
    val onPresets: () -> Unit,
    val onColumns: () -> Unit,
)

/**
 * The settings and every screen that is only reached from them.
 *
 * [onSaved] closes the screen of a field by itself, [onBack] at the request of the user.
 */
fun NavGraphBuilder.settingsScreens(
    onBack: () -> Unit,
    onOpen: (route: Any) -> Unit,
    onSaved: () -> Unit,
    links: SettingsLinks,
    licenses: LicenseFiles,
) {
    composable<SettingsRoute> {
        SettingsScreen(
            onBack = onBack,
            onFields = { onOpen(FieldListRoute) },
            onBackup = { onOpen(BackupRoute) },
            onLicenses = { onOpen(LicensesRoute) },
            links = links,
        )
    }
    composable<BackupRoute> { BackupScreen(onBack) }
    composable<LicensesRoute> { LicensesScreen(licenses, onBack) }
    composable<FieldListRoute> {
        FieldListScreen(
            onBack = onBack,
            onBuiltIn = { onOpen(BuiltInFieldRoute(it.name)) },
            onCustom = { onOpen(CustomFieldRoute(it)) },
            onNew = { onOpen(CustomFieldRoute()) },
        )
    }
    composable<BuiltInFieldRoute> { BuiltInFieldScreen(onBack) }
    composable<CustomFieldRoute> { CustomFieldScreen(onBack, onSaved) }
}
