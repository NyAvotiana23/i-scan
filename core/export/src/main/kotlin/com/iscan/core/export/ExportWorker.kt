package com.iscan.core.export

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject

private const val WORK_NAME = "export"
private const val CLEANUP_NAME = "export-cleanup"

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

/** The requests made to WorkManager. */
internal class ExportWork
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val manager get() = WorkManager.getInstance(context)

        fun start() = enqueue(ExistingWorkPolicy.REPLACE)

        fun cancel() {
            manager.cancelUniqueWork(WORK_NAME)
        }

        /** Continues an interrupted export now. */
        suspend fun resume() = enqueue(resumePolicy(manager.getWorkInfosForUniqueWorkFlow(WORK_NAME).first()))

        fun cleanLater() {
            val cleanup = OneTimeWorkRequestBuilder<ExportCleanupWorker>().setInitialDelay(SHARED_HOURS, TimeUnit.HOURS)
            manager.enqueueUniqueWork(CLEANUP_NAME, ExistingWorkPolicy.REPLACE, cleanup.build())
        }

        private fun enqueue(policy: ExistingWorkPolicy) {
            manager.enqueueUniqueWork(WORK_NAME, policy, OneTimeWorkRequestBuilder<ExportWorker>().build())
        }
    }

/**
 * Same rule as the reading queue: only the wait after an interruption, which can take hours, is replaced. Work in
 * progress goes on.
 */
internal fun resumePolicy(existing: List<WorkInfo>): ExistingWorkPolicy {
    val isWaitingToRetry = existing.any { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0 }
    return if (isWaitingToRetry) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
}
