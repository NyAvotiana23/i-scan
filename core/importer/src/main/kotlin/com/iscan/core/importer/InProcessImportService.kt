package com.iscan.core.importer

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import com.iscan.core.model.DocumentError
import com.iscan.core.model.DocumentRepository
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ImportService"
private const val FOLDER = "import"

/**
 * Imports as long as the application lives.
 *
 * ponytail: nothing is saved, so an import does not survive the end of the process and duplicates are only
 * known until then. To replace with WorkManager and the `ImportBatch` table of the database.
 */
@Singleton
internal class InProcessImportService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val preparer: ImportImagePreparer,
        private val documents: DocumentRepository,
    ) : ImportService {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val run = MutableStateFlow<ImportRun?>(null)
        private val fingerprints = MutableStateFlow(emptySet<String>())
        private var job: Job? = null

        override val current: Flow<ImportRun?> = run

        override suspend fun knownFingerprints(): Set<String> = fingerprints.value

        override suspend fun start(plan: ImportPlan) {
            val first =
                ImportRun(
                    id = plan.id,
                    state = ImportState.RUNNING,
                    doneImages = 0,
                    totalImages = plan.documents.sumOf { it.pages.size },
                    report = ImportReport(ignoredFiles = plan.ignoredFiles, failedFiles = plan.failedFiles),
                )
            if (!run.compareAndSet(null, first)) return
            // Taken before returning: the permission given by the picker ends with the screen.
            plan.files.forEach { changeGrant(it.uri, isTaken = true) }
            job = scope.launch { execute(plan) }
        }

        override suspend fun cancel() {
            job?.cancelAndJoin()
            run.update { if (it?.state == ImportState.RUNNING) it.copy(state = ImportState.CANCELLED) else it }
        }

        override suspend fun dismiss() = run.update { if (it?.state == ImportState.RUNNING) it else null }

        private suspend fun execute(plan: ImportPlan) {
            try {
                plan.documents.forEach { import(plan, it) }
                run.update { it?.copy(state = ImportState.DONE) }
            } finally {
                plan.files.forEach { changeGrant(it.uri, isTaken = false) }
            }
        }

        private suspend fun import(
            plan: ImportPlan,
            document: PlannedDocument,
        ) {
            val folder = File(context.cacheDir, FOLDER)
            val before = run.value?.doneImages ?: 0
            val failures =
                try {
                    folder.deleteRecursively()
                    create(plan, document, folder) { done -> run.update { it?.copy(doneImages = before + done) } }
                } finally {
                    folder.deleteRecursively()
                }
            if (failures.isEmpty()) {
                fingerprints.update { known ->
                    known +
                        document.pages.map { plan.files[it.file].sha256 }
                }
            }
            run.update { it?.after(document, before, failures) }
        }

        /** Returns the files that are not in the library in the end; none when the document was created. */
        private suspend fun create(
            plan: ImportPlan,
            document: PlannedDocument,
            folder: File,
            onImageReady: suspend (Int) -> Unit,
        ): List<FailedFile> =
            when (val images = preparer.prepare(plan, document, folder, onImageReady)) {
                is Outcome.Failure -> {
                    plan.failuresOf(document, images.error.uri, images.error.error)
                }

                is Outcome.Success -> {
                    when (val created = documents.create(plan.categoryId, images.value, DocumentSource.IMPORT)) {
                        is Outcome.Success -> emptyList()
                        is Outcome.Failure -> plan.failuresOf(document, failedUri = null, created.error.toImportError())
                    }
                }
            }

        private fun changeGrant(
            uri: ImageUri,
            isTaken: Boolean,
        ) {
            val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
            try {
                with(context.contentResolver) {
                    if (isTaken) {
                        takePersistableUriPermission(uri.value.toUri(), read)
                    } else {
                        releasePersistableUriPermission(uri.value.toUri(), read)
                    }
                }
            } catch (e: SecurityException) {
                // Some applications do not offer it: the file stays readable while the screen is open.
                Log.w(TAG, "No lasting permission for a file", e)
            }
        }
    }

private fun ImportRun.after(
    document: PlannedDocument,
    doneBefore: Int,
    failures: List<FailedFile>,
): ImportRun =
    copy(
        doneImages = doneBefore + document.pages.size,
        report =
            report.copy(
                importedDocuments = report.importedDocuments + if (failures.isEmpty()) 1 else 0,
                // A long PDF can fail in several documents.
                failedFiles = (report.failedFiles + failures).distinct(),
            ),
    )

private fun DocumentError.toImportError(): ImportError =
    when (this) {
        is DocumentError.Storage -> {
            if (cause == StorageError.UNREADABLE_IMAGE) ImportError.UNREADABLE else ImportError.WRITE_FAILED
        }

        else -> {
            ImportError.CATEGORY_CHANGED
        }
    }
