package com.iscan.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.BackupSummary
import kotlinx.coroutines.flow.MutableStateFlow

/** Saves nothing: a test moves [state] itself. */
class FakeBackupService : BackupService {
    override val state = MutableStateFlow<BackupState>(BackupState.Idle)

    override suspend fun save(uri: String) = Unit

    override suspend fun check(uri: String) = Unit

    override suspend fun restore() = Unit

    override suspend fun cancel() = dismiss()

    override suspend fun dismiss() {
        state.value = BackupState.Idle
    }

    override suspend fun resume() = Unit
}

/** Pictures of the backup and of the restoration, opened from the menu of the library. */
class BackupTour(
    private val compose: ComposeTestRule,
    private val service: FakeBackupService,
    private val capture: (String) -> Unit,
) {
    // 5 December 2026.
    private val summary = BackupSummary(createdAtMillis = 1_796_464_800_000, documentCount = 12, imageCount = 80)

    fun run() {
        compose.tapIcon("Plus d’options")
        compose.tap("Réglages")
        compose.tap("Sauvegarde et restauration")
        compose.awaitText("Choisir une sauvegarde")
        capture("sauvegarde")
        show(BackupState.Saving(progress = 0.4f), "Sauvegarde en cours…", "sauvegarde-progression")
        show(BackupState.Saved(summary.copy(missingImageCount = 2)), "Sauvegarde enregistrée.", "sauvegarde-terminee")
        show(BackupState.Failed(BackupError.DAMAGED), DAMAGED, "restauration-refusee")
        compose.tap("Compris")
        compose.awaitText("Choisir une sauvegarde")
        show(BackupState.Ready(summary), "Sauvegarde valide", "restauration-choix")
        compose.await(hasText("Restaurer") and isEnabled()).reveal().performClick()
        compose.awaitText("Remplacer toute la bibliothèque ?")
        capture("restauration-confirmation")
        Espresso.pressBack()
        show(BackupState.Restored, "Restauration terminée", "restauration-terminee")
        compose.tap("Compris")
        compose.awaitText("Choisir une sauvegarde")
        Espresso.pressBack()
        compose.awaitText("Pays des téléphones")
        Espresso.pressBack()
    }

    private fun show(
        state: BackupState,
        text: String,
        name: String,
    ) {
        service.state.value = state
        compose.awaitText(text)
        capture(name)
    }

    private companion object {
        const val DAMAGED = "Cette sauvegarde est incomplète ou abîmée. Vos documents n’ont pas changé."
    }
}
