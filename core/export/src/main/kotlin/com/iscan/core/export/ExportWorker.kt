package com.iscan.core.export

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportDestination
import com.iscan.core.model.ExportError
import com.iscan.core.model.ExportOptions
import com.iscan.core.model.ExportOverview
import com.iscan.core.model.ExportScope
import com.iscan.core.model.ExportService
import com.iscan.core.model.ExportState
import com.iscan.core.model.ExportStore
import com.iscan.core.model.Outcome
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val WORK_NAME = "export"
private const val CLEANUP_NAME = "export-cleanup"

/** Time left to the application that received the files. */
private const val SHARED_HOURS = 1L

// As in OcrWorker: this avoids replacing the worker factory for the whole application.
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ExportDependencies {
    // Its own name: every entry point ends up in the same class.
    fun exportRunner(): ExportRunner
}

private fun Context.runner(): ExportRunner =
    EntryPointAccessors.fromApplication<ExportDependencies>(applicationContext).exportRunner()

/** Runs the export in the background. WorkManager starts it again after a restart of the phone. */
internal class ExportWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.runner().run()
        return Result.success()
    }
}

/** Deletes the files that were shared. */
internal class ExportCleanupWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.runner().clean()
        return Result.success()
    }
}

@Singleton
class WorkManagerExportService
    @Inject
    internal constructor(
        @param:ApplicationContext private val context: Context,
        private val store: ExportStore,
        private val journal: ExportJournal,
        private val runner: ExportRunner,
        private val saver: ExportSaver,
    ) : ExportService {
        /** One request at a time. A request goes to its end even if its screen is closed. */
        private val requests = Mutex()

        private val work get() = WorkManager.getInstance(context)

        override val state: StateFlow<ExportState> =
            journal.state.stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.Eagerly,
                ExportState.Idle,
            )

        override fun observeOverview(
            scope: ExportScope,
            content: ExportContent,
        ): Flow<ExportOverview> =
            store
                .observeContents(scope)
                .conflate()
                .map { contents ->
                    ExportOverview(
                        documentCount = contents.documentIds.size,
                        estimatedBytes = store.summaryOf(contents, content).estimateSize(content),
                        unreadCount = contents.unreadCount,
                        categoryIds = contents.categoryIds,
                    )
                }.flowOn(Dispatchers.Default)

        override suspend fun start(
            options: ExportOptions,
            waitForOcr: Boolean,
        ) = request {
            if (journal.current()?.isActive == true) return@request
            val contents = store.observeContents(options.scope).first()
            val state =
                if (waitForOcr && contents.unreadCount > 0) {
                    ExportState.WaitingForOcr(contents.unreadCount)
                } else {
                    ExportState.Running(0, contents.imageCount)
                }
            journal.replace(options.toStorage(UUID.randomUUID().toString(), OffsetDateTime.now(), waitForOcr), state)
            work.cancelUniqueWork(CLEANUP_NAME)
            enqueue(ExistingWorkPolicy.REPLACE)
        }

        override suspend fun cancel() =
            request {
                if (journal.current()?.isActive == true) {
                    journal.replace(null)
                    work.cancelUniqueWork(WORK_NAME)
                    runner.clean()
                }
            }

        override suspend fun save(destination: ExportDestination): Outcome<Unit, ExportError> {
            val export = journal.current()
            val done = journal.state.first() as? ExportState.Done
            if (export == null || done == null) return Outcome.Failure(ExportError.WRITE_FAILED)
            return saver.save(done.result.files, destination).also { outcome ->
                if (outcome is Outcome.Success) journal.change(export.id) { it.copy(isSaved = true) }
            }
        }

        override suspend fun markShared() =
            request {
                journal.current()?.let { export -> journal.change(export.id) { it.copy(isShared = true) } }
            }

        override suspend fun dismiss() =
            request {
                val export = journal.current()
                if (export != null && !export.isActive) close(export)
            }

        override suspend fun resume() =
            request {
                val export = journal.current()
                when {
                    export == null -> Unit
                    export.isActive -> enqueue(ExistingWorkPolicy.KEEP)
                    export.isSaved || export.isShared -> close(export)
                }
            }

        private suspend fun close(export: StoredExport) {
            journal.replace(null)
            if (export.isShared) {
                val cleanup =
                    OneTimeWorkRequestBuilder<ExportCleanupWorker>().setInitialDelay(SHARED_HOURS, TimeUnit.HOURS)
                work.enqueueUniqueWork(CLEANUP_NAME, ExistingWorkPolicy.REPLACE, cleanup.build())
            } else {
                runner.clean()
            }
        }

        private suspend fun request(block: suspend () -> Unit) =
            withContext(NonCancellable + Dispatchers.Default) { requests.withLock { block() } }

        private fun enqueue(policy: ExistingWorkPolicy) {
            work.enqueueUniqueWork(WORK_NAME, policy, OneTimeWorkRequestBuilder<ExportWorker>().build())
        }
    }
