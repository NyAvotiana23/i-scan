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
import com.iscan.core.model.StorageError
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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

/** Creates the documents of the import in progress, one after the other. */
@Singleton
internal class ImportRunner
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val preparer: ImportImagePreparer,
        private val store: ImportStore,
        private val grants: UriGrants,
    ) {
        private val root = File(context.cacheDir, FOLDER)

        /** A worker that was stopped may still be ending when the next one starts. */
        private val running = Mutex()

        val progress = MutableStateFlow<DocumentProgress?>(null)

        /** Returns false when the end of the import could not be saved, and must be tried again. */
        suspend fun run(): Boolean =
            running.withLock {
                val import = store.observe().first()
                if (import?.state != ImportState.RUNNING) return true
                val plan = ImportPlan.fromJson(import.plan)
                plan.remaining(import.results.mapTo(mutableSetOf()) { it.key }).forEach { import(plan, it) }
                File(root, plan.id).deleteRecursively()
                // Before the end is saved: after an interruption here, the import runs again and does it.
                grants.release(plan.files)
                store.close(plan.id, ImportState.DONE) is Outcome.Success
            }

        /** Deletes the temporary files of an import that is over, once the work on it has stopped. */
        suspend fun clean(importId: String) {
            running.withLock { File(root, importId).deleteRecursively() }
        }

        private suspend fun import(
            plan: ImportPlan,
            document: PlannedDocument,
        ) {
            currentCoroutineContext().ensureActive()
            val folder = File(File(root, plan.id), document.key)
            val failure =
                if (store.startDocument(plan.id, document.key) > ImportConfig.MAX_ATTEMPTS) {
                    ImportFailure(ImportError.INTERRUPTED.name, uri = null)
                } else {
                    create(plan, document, folder)
                }
            if (failure != null) store.fail(plan.id, document.key, failure)
            folder.deleteRecursively()
        }

        /** Returns null once the document is created. */
        private suspend fun create(
            plan: ImportPlan,
            document: PlannedDocument,
            folder: File,
        ): ImportFailure? =
            try {
                val prepared =
                    preparer.prepare(plan, document, folder) { count, isNew ->
                        progress.value = DocumentProgress(document.key, count)
                        if (isNew) store.resetAttempts(plan.id)
                    }
                when (prepared) {
                    is Outcome.Failure -> ImportFailure(prepared.error.error.name, prepared.error.uri.value)
                    is Outcome.Success -> save(plan, document, prepared.value)
                }
            } catch (e: CancellationException) {
                // Stopped by Android or by the user, not by this document.
                withContext(NonCancellable) { store.resetAttempts(plan.id) }
                throw e
            }

        private suspend fun save(
            plan: ImportPlan,
            document: PlannedDocument,
            images: List<ImageUri>,
        ): ImportFailure? {
            val files = document.pages.map { plan.files[it.file] }
            val imported =
                images.zip(files) { uri, file ->
                    ImportedImage(uri, ImageOrigin(file.name, file.originalDate, file.sha256))
                }
            val result = store.createDocument(plan.id, document.key, plan.categoryId, imported)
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
                else -> ImportError.WRITE_FAILED
            }
        }

        else -> {
            ImportError.CATEGORY_CHANGED
        }
    }
