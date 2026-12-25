package com.iscan.core.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Android stops a work after about ten minutes: a library that needs longer would never end. */
private const val MAX_ATTEMPTS = 3

/** Runs the request in the background. WorkManager starts it again after a restart of the phone. */
internal class BackupWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    // As in OcrWorker: this avoids replacing the worker factory for the whole application.
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        // Its own name: every entry point ends up in the same class.
        fun backupRunner(): BackupRunner
    }

    override suspend fun doWork(): Result {
        val runner = EntryPointAccessors.fromApplication<Dependencies>(applicationContext).backupRunner()
        if (runAttemptCount < MAX_ATTEMPTS) runner.run() else runner.giveUp()
        return Result.success()
    }
}
