package com.iscan.core.ocr

import android.content.Context
import android.database.SQLException
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.iscan.core.model.OcrQueue
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

private const val TAG = "OcrWorker"
private const val WORK_NAME = "ocr"

/** Runs the queue in the background. WorkManager starts it again after a restart of the phone. */
internal class OcrWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    // WorkManager creates the worker itself: this avoids replacing its factory for the whole application.
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun processor(): OcrProcessor
    }

    override suspend fun doWork(): Result =
        try {
            EntryPointAccessors.fromApplication<Dependencies>(applicationContext).processor().run()
            Result.success()
        } catch (e: SQLException) {
            // Such as a full phone. Only the kind of failure: the message could contain the text being saved.
            Log.w(TAG, "Queue interrupted: ${e.javaClass.simpleName}")
            Result.retry()
        }
}

internal class WorkManagerOcrQueue
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : OcrQueue {
        override fun start() {
            // Appended rather than ignored: a worker about to end may already have found the queue empty.
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    WORK_NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    OneTimeWorkRequestBuilder<OcrWorker>().build(),
                )
        }
    }
