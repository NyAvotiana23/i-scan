package com.iscan.core.export.testing

import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Exports nothing: a test chooses [overview] and moves [state] itself. */
class FakeExportService : ExportService {
    val overview = MutableStateFlow(ExportOverview(0, 0, 0, emptySet()))
    override val state = MutableStateFlow<ExportState>(ExportState.Idle)

    /** Scopes whose overview was asked for, oldest first. */
    val scopes = mutableListOf<ExportScope>()

    /** Exports started, oldest first. */
    val started = mutableListOf<ExportOptions>()
    val destinations = mutableListOf<ExportDestination>()
    var isShared = false
    var refusal: ExportError? = null

    override fun observeOverview(
        scope: ExportScope,
        content: ExportContent,
    ): Flow<ExportOverview> {
        scopes += scope
        return overview
    }

    override suspend fun start(
        options: ExportOptions,
        waitForOcr: Boolean,
    ) {
        started += options
        state.value =
            if (waitForOcr) {
                ExportState.WaitingForOcr(overview.value.unreadCount)
            } else {
                ExportState.Running(0, overview.value.documentCount)
            }
    }

    override suspend fun cancel() {
        state.value = ExportState.Idle
    }

    override suspend fun save(destination: ExportDestination): Outcome<Unit, ExportError> {
        destinations += destination
        refusal?.let { return Outcome.Failure(it) }
        deliver()
        return Outcome.Success(Unit)
    }

    override suspend fun awaitSaving() = Unit

    override suspend fun markShared() {
        isShared = true
        deliver()
    }

    private fun deliver() = state.update { if (it is ExportState.Done) it.copy(isDelivered = true) else it }

    override suspend fun dismiss() {
        state.value = ExportState.Idle
    }

    override suspend fun resume() = Unit
}
