package com.iscan.core.importer

import android.content.Context
import android.database.SQLException
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iscan.core.model.ImportState
import com.iscan.core.model.ImportStore
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ImportWorker"
private const val WORK_NAME = "import"

/** Runs the import in the background. WorkManager starts it again after a restart of the phone. */
internal class ImportWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    // As in OcrWorker: this avoids replacing the worker factory for the whole application.
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun runner(): ImportRunner
    }

    override suspend fun doWork(): Result =
        try {
            val runner = EntryPointAccessors.fromApplication<Dependencies>(applicationContext).runner()
            if (runner.run()) Result.success() else Result.retry()
        } catch (e: SQLException) {
            // Such as a full phone. Only the kind of failure: the message could contain the name of a file.
            Log.w(TAG, "Import interrupted: ${e.javaClass.simpleName}")
            Result.retry()
        }
}

@Singleton
internal class WorkManagerImportService
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val store: ImportStore,
        private val runner: ImportRunner,
        private val grants: UriGrants,
    ) : ImportService {
        /** The import started since the application was opened, if any. */
        @Volatile
        private var startedId: String? = null

        override val current: Flow<ImportRun?> =
            combine(store.observe(), runner.progress) { stored, progress ->
                stored?.let { ImportPlan.fromJson(it.plan).toRun(it, progress, isResumed = it.id != startedId) }
            }.flowOn(Dispatchers.Default)

        override suspend fun knownFingerprints(): Set<String> = store.fingerprints()

        override suspend fun start(plan: ImportPlan): Outcome<Unit, StorageError> =
            withContext(NonCancellable + Dispatchers.Default) {
                if (store.observe().first() != null) return@withContext Outcome.Success(Unit)
                // The permission given by the picker ends with the screen.
                grants.take(plan.files)
                startedId = plan.id
                when (val added = store.add(plan.id, plan.toJson())) {
                    is Outcome.Success -> {
                        if (added.value) enqueue()
                        Outcome.Success(Unit)
                    }

                    is Outcome.Failure -> {
                        grants.release(plan.files)
                        added
                    }
                }
            }

        override suspend fun cancel(): Outcome<Unit, StorageError> =
            withContext(NonCancellable + Dispatchers.Default) {
                val import = store.observe().first() ?: return@withContext Outcome.Success(Unit)
                val result = store.close(import.id, ImportState.CANCELLED)
                if (result is Outcome.Success) {
                    // Before waiting for the worker: the user may already be importing the same files again.
                    grants.release(ImportPlan.fromJson(import.plan).files)
                    WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
                    runner.clean(import.id)
                }
                result
            }

        override suspend fun dismiss(): Outcome<Unit, StorageError> {
            val import = store.observe().first() ?: return Outcome.Success(Unit)
            return store.delete(import.id)
        }

        override suspend fun resume() {
            val import = store.observe().first() ?: return
            if (import.state == ImportState.RUNNING) {
                withContext(Dispatchers.Default) { enqueue() }
            } else {
                // The application may have stopped just after the user cancelled.
                grants.release(ImportPlan.fromJson(import.plan).files)
                runner.clean(import.id)
            }
        }

        /** Replaces a work waiting for its next attempt, which could take hours. Nothing done is lost. */
        private fun enqueue() {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<ImportWorker>().build(),
                )
        }
    }
