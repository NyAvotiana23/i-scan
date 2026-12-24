package com.iscan.feature.export

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/** [documentIds] are the documents selected in the library, if any. Read back by [ExportViewModel]. */
@Serializable
class ExportRoute(
    val documentIds: LongArray = longArrayOf(),
)

@Serializable
data object ExportColumnsRoute

@Serializable
data object PromptListRoute

@Serializable
data object PresetListRoute

/** A new prompt when [promptId] is null, filled with [name] and the text of [copyOf]. Read by [PromptEditViewModel]. */
@Serializable
internal data class PromptEditRoute(
    val promptId: Long? = null,
    val copyOf: Long? = null,
    val name: String = "",
)

/** Every screen of this module. The lists of prompts and presets, and the columns, can be opened from anywhere. */
fun NavGraphBuilder.exportScreens(navController: NavController) {
    val back: () -> Unit = { navController.popBackStack() }
    composable<ExportRoute> {
        ExportScreen(
            ExportLinks(
                back = back,
                columns = { navController.navigate(ExportColumnsRoute) },
                prompts = { navController.navigate(PromptListRoute) },
                presets = { navController.navigate(PresetListRoute) },
            ),
        )
    }
    composable<ExportColumnsRoute> { ExportColumnsScreen(back) }
    composable<PresetListRoute> { PresetListScreen(back) }
    composable<PromptListRoute> {
        val copyName = stringResource(R.string.export_prompt_copy_name)
        PromptListScreen(
            onBack = back,
            onNew = { navController.navigate(PromptEditRoute()) },
            onEdit = { navController.navigate(PromptEditRoute(promptId = it.id)) },
            onDuplicate = {
                navController.navigate(PromptEditRoute(copyOf = it.id, name = copyName.format(it.name)))
            },
        )
    }
    composable<PromptEditRoute> { PromptEditScreen(back) }
}

/** Where the export screen leads. */
internal class ExportLinks(
    val back: () -> Unit,
    val columns: () -> Unit,
    val prompts: () -> Unit,
    val presets: () -> Unit,
)
