package com.iscan.core.importer

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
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
import kotlinx.coroutines.CancellationException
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

    override suspend fun doWork(): Result {
        val result =
            runCatching { EntryPointAccessors.fromApplication<Dependencies>(applicationContext).runner().run() }
        val failure = result.exceptionOrNull()
        if (failure is CancellationException) throw failure
        // Whatever happened, such as a full phone, an import must not stay in progress without any work. The one
        // that fails each time ends too: its document is given up after a few attempts.
        if (failure != null) Log.w(TAG, "Import interrupted: ${failure.javaClass.simpleName}")
        return if (result.getOrDefault(false)) Result.success() else Result.retry()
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

        override suspend fun start(plan: ImportPlan): Outcome<Boolean, StorageError> =
            withContext(NonCancellable + Dispatchers.Default) {
                if (store.observe().first() != null) return@withContext Outcome.Success(false)
                // The permission given by the picker ends with the screen.
                grants.take(plan.files)
                startedId = plan.id
                val added = store.add(plan.id, plan.toJson())
                when (added) {
                    is Outcome.Success -> if (added.value) enqueue()
                    is Outcome.Failure -> grants.release(plan.files)
                }
                added
            }

        override suspend fun retry(): Outcome<Unit, StorageError> =
            withContext(NonCancellable + Dispatchers.Default) {
                val import = store.observe().first() ?: return@withContext Outcome.Success(Unit)
                store.reopen(import.id).also { if (it is Outcome.Success) enqueue() }
            }

        override suspend fun cancel(): Outcome<Unit, StorageError> =
            withContext(NonCancellable + Dispatchers.Default) {
                val import = store.observe().first() ?: return@withContext Outcome.Success(Unit)
                val result = store.close(import.id, ImportState.CANCELLED)
                if (result is Outcome.Success) {
                    // Before waiting for the worker: the user may already be importing the same files again.
                    grants.release(ImportPlan.fromJson(import.plan).files)
                    WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
                    runner.clean()
                }
                result
            }

        override suspend fun dismiss(): Outcome<Unit, StorageError> {
            val import = store.observe().first() ?: return Outcome.Success(Unit)
            return store.delete(import.id)
        }

        override suspend fun resume() {
            val import = store.observe().first()
            when (import?.state) {
                ImportState.RUNNING -> {
                    withContext(Dispatchers.Default) { enqueue() }
                }

                // The user has to make room first.
                ImportState.SUSPENDED -> {
                    Unit
                }

                // The application may have stopped just after the user cancelled.
                else -> {
                    import?.let { grants.release(ImportPlan.fromJson(it.plan).files) }
                    runner.clean()
                }
            }
        }

        private suspend fun enqueue() {
            val manager = WorkManager.getInstance(context)
            val existing = manager.getWorkInfosForUniqueWorkFlow(WORK_NAME).first()
            manager.enqueueUniqueWork(
                WORK_NAME,
                startPolicy(existing),
                OneTimeWorkRequestBuilder<ImportWorker>().build(),
            )
        }
    }

/**
 * Same rule as the reading queue: only the wait after a failure, which can take hours, is replaced. Work in
 * progress goes on, and the one added after it finds nothing left to do.
 */
internal fun startPolicy(existing: List<WorkInfo>): ExistingWorkPolicy {
    val isWaitingToRetry = existing.any { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0 }
    return if (isWaitingToRetry) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE
}
