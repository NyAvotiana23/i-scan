package com.iscan.core.backup

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.iscan.core.backup.LibrarySwap.Step
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.isActive
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "BackupService"
private const val WORK_NAME = "backup"

@Singleton
class WorkManagerBackupService
    @Inject
    internal constructor(
        @param:ApplicationContext private val context: Context,
        private val journal: BackupJournal,
        private val runner: BackupRunner,
        private val document: BackupDocument,
        private val swap: LibrarySwap,
        private val closer: LibraryCloser,
    ) : BackupService {
        /** A request goes to its end even if its screen is closed. */
        private val requests = Mutex()

        private val work get() = WorkManager.getInstance(context)

        override val state: StateFlow<BackupState> =
            journal.state.stateIn(
                CoroutineScope(SupervisorJob() + Dispatchers.Default),
                SharingStarted.Eagerly,
                BackupState.Idle,
            )

        override suspend fun save(uri: String) = start(uri, BackupState.Saving())

        override suspend fun check(uri: String) = start(uri, BackupState.Checking())

        private suspend fun start(
            uri: String,
            state: BackupState,
        ) = request {
            if (journal.current()?.state?.isActive == true) return@request
            document.keepAccess(uri)
            journal.replace(BackupRequest(UUID.randomUUID().toString(), uri, state))
            enqueue(ExistingWorkPolicy.REPLACE)
        }

        override suspend fun restore() =
            request {
                if (journal.current()?.state !is BackupState.Ready) return@request
                if (!swap.isPrepared) {
                    journal.fail(BackupError.COPY_LOST)
                    return@request
                }
                closer.stopWork()
                try {
                    withContext(Dispatchers.IO) { swap.request() }
                } catch (e: IOException) {
                    Log.w(TAG, "Library not replaced: ${e.javaClass.simpleName}")
                    journal.fail(BackupError.NOT_REPLACED)
                }
                closer.restart()
            }

        override suspend fun cancel() =
            request {
                val current = journal.current() ?: return@request
                if (current.state.isActive || current.state is BackupState.Ready) {
                    val cancelled = journal.replace(null) ?: current
                    work.cancelUniqueWork(WORK_NAME)
                    // Waits for the end of the work, which could otherwise still write.
                    runner.clean()
                    if (cancelled.state is BackupState.Saving) document.discard(cancelled)
                    document.forget(current.uri)
                }
            }

        override suspend fun dismiss() =
            request {
                val current = journal.current()
                if (current != null && !current.state.isActive) {
                    journal.replace(null)
                    runner.clean()
                }
            }

        override suspend fun resume() =
            request {
                when (swap.step()) {
                    Step.OPENED -> {
                        // Only now: the import and the export of the former library need them if it comes back.
                        document.forgetAll()
                        journal.replace(BackupRequest(id = "", uri = "", BackupState.Restored))
                        withContext(Dispatchers.IO) { swap.clear() }
                    }

                    Step.REVERTED -> {
                        journal.fail(BackupError.REVERTED)
                        withContext(Dispatchers.IO) { swap.clear() }
                    }

                    // The start of the application could not replace anything.
                    Step.REQUESTED -> {
                        journal.fail(BackupError.NOT_REPLACED)
                        withContext(Dispatchers.IO) { swap.abandon() }
                    }

                    else -> {
                        Unit
                    }
                }
                if (journal.current()?.state?.isActive == true) enqueue(ExistingWorkPolicy.KEEP) else runner.clean()
            }

        private suspend fun BackupJournal.fail(error: BackupError) =
            replace(BackupRequest(id = "", uri = "", BackupState.Failed(error)))

        private suspend fun request(block: suspend () -> Unit) =
            withContext(NonCancellable + Dispatchers.Default) { requests.withLock { block() } }

        private fun enqueue(policy: ExistingWorkPolicy) {
            work.enqueueUniqueWork(WORK_NAME, policy, OneTimeWorkRequestBuilder<BackupWorker>().build())
        }
    }
