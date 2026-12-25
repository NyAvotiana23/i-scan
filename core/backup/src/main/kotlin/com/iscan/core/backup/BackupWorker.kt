package com.iscan.core.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

private const val TAG = "BackupWorker"

/** Each attempt starts from the beginning: a work that Android keeps stopping would never end. */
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
        if (runAttemptCount < MAX_ATTEMPTS) {
            enterForeground(runner)
            runner.run()
        } else {
            runner.giveUp()
        }
        return Result.success()
    }

    /** Ordinary work is stopped after about ten minutes, which is not enough for a large library. */
    private suspend fun enterForeground(runner: BackupRunner) {
        val isSaving = runner.isSaving() ?: return
        try {
            setForeground(applicationContext.backupForeground(isSaving))
        } catch (e: IllegalStateException) {
            // Android refuses it when the application is not on the screen, such as after a restart of the phone.
            Log.i(TAG, "Work in the background: ${e.javaClass.simpleName}")
        }
    }
}
