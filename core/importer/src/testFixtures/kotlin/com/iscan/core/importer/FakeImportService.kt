package com.iscan.core.importer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the import in memory. The test moves it forward with [advance] and [finish]. */
class FakeImportService(
    private val fingerprints: Set<String> = emptySet(),
    run: ImportRun? = null,
) : ImportService {
    override val current = MutableStateFlow(run)

    /** Plans received, oldest first. */
    val plans = mutableListOf<ImportPlan>()

    override suspend fun knownFingerprints(): Set<String> = fingerprints

    override suspend fun start(plan: ImportPlan) {
        if (current.value != null) return
        plans += plan
        current.value =
            ImportRun(
                id = plan.id,
                state = ImportState.RUNNING,
                doneImages = 0,
                totalImages = plan.documents.sumOf { it.pages.size },
                report = ImportReport(ignoredFiles = plan.ignoredFiles, failedFiles = plan.failedFiles),
            )
    }

    override suspend fun cancel() = current.update { it?.copy(state = ImportState.CANCELLED) }

    override suspend fun dismiss() {
        current.value = null
    }

    fun advance(doneImages: Int) = current.update { it?.copy(doneImages = doneImages) }

    fun finish(importedDocuments: Int) =
        current.update {
            it?.copy(
                state = ImportState.DONE,
                doneImages = it.totalImages,
                report = it.report.copy(importedDocuments = importedDocuments),
            )
        }
}
