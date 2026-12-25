package com.iscan.core.importer

import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportState
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImport
import kotlinx.coroutines.flow.Flow

/** Runs imports in the background, one at a time. */
interface ImportService {
    /**
     * The import in progress, or the last one until [dismiss], so that its report is never missed.
     *
     * An import interrupted by Android appears here again by itself, with [ImportRun.isResumed].
     */
    val current: Flow<ImportRun?>

    /** Fingerprints of the files whose documents are still in the library. */
    suspend fun knownFingerprints(): Set<String>

    /** Returns once [plan] is safe, or false if there is already an import, or a report not dismissed yet. */
    suspend fun start(plan: ImportPlan): Outcome<Boolean, StorageError>

    /** Stops the import in progress. The documents already created are kept, and none is left incomplete. */
    suspend fun cancel(): Outcome<Unit, StorageError>

    /** Forgets a finished import, once its report has been read. */
    suspend fun dismiss(): Outcome<Unit, StorageError>

    /** Continues an import suspended because the phone was full. */
    suspend fun retry(): Outcome<Unit, StorageError>

    /** Continues an interrupted import. Call it when the application starts. */
    suspend fun resume()
}

/** Progress of an import, then its result. */
data class ImportRun(
    /** Identifier of the plan. */
    val id: String,
    val state: ImportState,
    val doneImages: Int,
    val totalImages: Int,
    val report: ImportReport,
    /** Continued after Android or the user closed the application. */
    val isResumed: Boolean = false,
)

/** Grows during the import; final once it is over. */
data class ImportReport(
    val importedDocuments: Int = 0,
    /** Names of the duplicates and files that the user left out. */
    val ignoredFiles: List<String> = emptyList(),
    /** Files unreadable before the import, and those of the documents that could not be created. */
    val failedFiles: List<FailedFile> = emptyList(),
)

/** Every file of [document] is missing from the library, not only the one that failed: the report names them all. */
internal fun ImportPlan.failuresOf(
    document: PlannedDocument,
    failedUri: ImageUri?,
    error: ImportError,
): List<FailedFile> =
    document.pages.map { files[it.file] }.distinct().map { file ->
        val isCause = failedUri == null || file.uri == failedUri
        FailedFile(file.uri, file.name, if (isCause) error else ImportError.DOCUMENT_INCOMPLETE)
    }

/** Images ready in the document being created. It is only kept in memory. */
internal data class DocumentProgress(
    val key: String,
    val images: Int,
)

/** What the screen shows of an import: everything comes from the plan and from the documents already handled. */
internal fun ImportPlan.toRun(
    stored: StoredImport,
    progress: DocumentProgress?,
    isResumed: Boolean,
): ImportRun {
    val results = stored.results.associateBy { it.key }
    val failures =
        documents.flatMap { document ->
            val failure = results[document.key]?.failure ?: return@flatMap emptyList()
            failuresOf(document, failure.uri?.let(::ImageUri), ImportError.valueOf(failure.error))
        }
    return ImportRun(
        id = id,
        state = stored.state,
        doneImages =
            documents.sumOf {
                when (it.key) {
                    in results -> it.pages.size
                    progress?.key -> progress.images
                    else -> 0
                }
            },
        totalImages = documents.sumOf { it.pages.size },
        report =
            ImportReport(
                importedDocuments = results.values.count { it.failure == null },
                ignoredFiles = ignoredFiles,
                // A long PDF can fail in several documents.
                failedFiles = (failedFiles + failures).distinct(),
            ),
        isResumed = isResumed,
    )
}
