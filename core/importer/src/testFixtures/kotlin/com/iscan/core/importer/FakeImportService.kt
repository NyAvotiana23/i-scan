package com.iscan.core.importer

import com.iscan.core.model.ImportState
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Keeps the import in memory. The test moves it forward with [advance] and [finish]. */
class FakeImportService(
    private val fingerprints: Set<String> = emptySet(),
    run: ImportRun? = null,
) : ImportService {
    override val current = MutableStateFlow(run)

    /** Answer to the next plans, instead of accepting them. */
    var refusal: StorageError? = null

    /** Plans received, oldest first. */
    val plans = mutableListOf<ImportPlan>()

    override suspend fun knownFingerprints(): Set<String> = fingerprints

    override suspend fun start(plan: ImportPlan): Outcome<Unit, StorageError> {
        refusal?.let { return Outcome.Failure(it) }
        if (current.value != null) return Outcome.Success(Unit)
        plans += plan
        current.value =
            ImportRun(
                id = plan.id,
                state = ImportState.RUNNING,
                doneImages = 0,
                totalImages = plan.documents.sumOf { it.pages.size },
                report = ImportReport(ignoredFiles = plan.ignoredFiles, failedFiles = plan.failedFiles),
            )
        return Outcome.Success(Unit)
    }

    override suspend fun cancel(): Outcome<Unit, StorageError> {
        current.update { it?.copy(state = ImportState.CANCELLED) }
        return Outcome.Success(Unit)
    }

    override suspend fun dismiss(): Outcome<Unit, StorageError> {
        current.value = null
        return Outcome.Success(Unit)
    }

    override suspend fun resume() = Unit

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
