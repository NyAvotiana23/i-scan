package com.iscan.core.importer

import android.content.Context
import com.iscan.core.model.DocumentError
import com.iscan.core.model.ImageOrigin
import com.iscan.core.model.ImageUri
import com.iscan.core.model.ImportFailure
import com.iscan.core.model.ImportState
import com.iscan.core.model.ImportStore
import com.iscan.core.model.ImportedImage
import com.iscan.core.model.Outcome
import com.iscan.core.model.StepListener
import com.iscan.core.model.StorageError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val FOLDER = "import"

/** Its copy and its conversion, by `ImageStore`. */
private const val STEPS_PER_IMAGE = 2

/** Creates the documents of the import in progress, one after the other. */
@Singleton
internal class ImportRunner
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val preparer: ImportImagePreparer,
        private val store: ImportStore,
        private val grants: UriGrants,
    ) {
        private val root = File(context.cacheDir, FOLDER)

        /** A worker that was stopped may still be ending when the next one starts. */
        private val running = Mutex()

        val progress = MutableStateFlow<DocumentProgress?>(null)

        /** Returns false when the result could not be saved, and must be tried again. */
        suspend fun run(): Boolean =
            running.withLock {
                val import = store.observe().first()
                if (import?.state != ImportState.RUNNING) return true
                val plan = ImportPlan.fromJson(import.plan)
                val remaining = plan.remaining(import.results.mapTo(mutableSetOf()) { it.key })
                val hasRoom = PdfSession(context).use { pdfs -> importAll(plan, remaining, pdfs) }
                File(root, plan.id).deleteRecursively()
                // Before the end is saved: after an interruption here, the import runs again and does it.
                if (hasRoom) grants.release(plan.files)
                store.close(plan.id, if (hasRoom) ImportState.DONE else ImportState.SUSPENDED) is Outcome.Success
            }

        /** Deletes the temporary files of an import that is over, once the work on it has stopped. */
        suspend fun clean() {
            running.withLock { withContext(Dispatchers.IO) { root.deleteRecursively() } }
        }

        /** Stops and returns false when the phone is full: every other document would fail for the same reason. */
        private suspend fun importAll(
            plan: ImportPlan,
            documents: List<PlannedDocument>,
            pdfs: PdfSession,
        ): Boolean {
            val lastUses = mutableMapOf<ImageUri, Int>()
            documents.forEachIndexed { index, document ->
                document.pages.forEach { lastUses[plan.files[it.file].uri] = index }
            }
            return documents.withIndex().all { (index, document) ->
                val failure = import(plan, document, pdfs)
                pdfs.keepOnly { lastUses.getValue(it) > index }
                failure?.error != ImportError.NOT_ENOUGH_SPACE.name
            }
        }

        private suspend fun import(
            plan: ImportPlan,
            document: PlannedDocument,
            pdfs: PdfSession,
        ): ImportFailure? {
            currentCoroutineContext().ensureActive()
            val folder = File(File(root, plan.id), document.key)
            val failure =
                if (store.startDocument(plan.id, document.key) > ImportConfig.MAX_ATTEMPTS) {
                    ImportFailure(ImportError.INTERRUPTED.name, uri = null)
                } else {
                    create(plan, document, folder, pdfs)
                }
            if (failure != null && failure.error != ImportError.NOT_ENOUGH_SPACE.name) {
                store.fail(plan.id, document.key, failure)
            }
            folder.deleteRecursively()
            return failure
        }

        /** Returns null once the document is created. */
        private suspend fun create(
            plan: ImportPlan,
            document: PlannedDocument,
            folder: File,
            pdfs: PdfSession,
        ): ImportFailure? =
            try {
                val pdfPages = document.pages.count { plan.files[it.file].format == ImportFormat.PDF }
                val onStep = stepsOf(plan, document, total = pdfPages + STEPS_PER_IMAGE * document.pages.size)
                when (val prepared = preparer.prepare(plan, document, folder, pdfs, onStep)) {
                    is Outcome.Failure -> {
                        ImportFailure(prepared.error.error.name, prepared.error.uri.value)
                    }

                    is Outcome.Success -> {
                        save(plan, document, prepared.value) { done, isNew -> onStep(pdfPages + done, isNew) }
                    }
                }
            } catch (e: CancellationException) {
                // Stopped by Android or by the user, not by this document.
                withContext(NonCancellable) { store.resetAttempts(plan.id) }
                throw e
            }

        /** The first new step is enough to prove that the document moves forward. */
        private fun stepsOf(
            plan: ImportPlan,
            document: PlannedDocument,
            total: Int,
        ): StepListener {
            var isMoving = false
            return { done, isNew ->
                progress.value = DocumentProgress(document.key, document.pages.size * done / total)
                if (isNew && !isMoving) {
                    isMoving = true
                    store.resetAttempts(plan.id)
                }
            }
        }

        private suspend fun save(
            plan: ImportPlan,
            document: PlannedDocument,
            images: List<ImageUri>,
            onStep: StepListener,
        ): ImportFailure? {
            val files = document.pages.map { plan.files[it.file] }
            val imported =
                images.zip(files) { uri, file ->
                    ImportedImage(uri, ImageOrigin(file.name, file.originalDate, file.sha256))
                }
            val result = store.createDocument(plan.id, document.key, plan.categoryId, imported, onStep)
            val error = (result as? Outcome.Failure)?.error ?: return null
            val missing = (error as? DocumentError.Storage)?.missingImages?.firstOrNull()
            return ImportFailure(error.toImportError().name, missing?.let { files[it - 1].uri.value })
        }
    }

private fun DocumentError.toImportError(): ImportError =
    when (this) {
        is DocumentError.Storage -> {
            when (cause) {
                StorageError.UNREADABLE_IMAGE -> ImportError.UNREADABLE
                StorageError.OUT_OF_MEMORY -> ImportError.NOT_ENOUGH_MEMORY
                StorageError.NOT_ENOUGH_SPACE -> ImportError.NOT_ENOUGH_SPACE
                else -> ImportError.WRITE_FAILED
            }
        }

        else -> {
            ImportError.CATEGORY_CHANGED
        }
    }
