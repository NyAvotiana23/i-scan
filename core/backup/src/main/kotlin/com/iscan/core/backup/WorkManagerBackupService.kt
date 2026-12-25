package com.iscan.core.backup

import android.content.Context
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import com.iscan.core.backup.LibrarySwap.Step
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupService
import com.iscan.core.model.BackupState
import com.iscan.core.model.LibraryDatabase
import com.iscan.core.model.isActive
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
        private val library: LibraryDatabase,
        private val swap: LibrarySwap,
        private val restarter: AppRestarter,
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
                // What was waiting belongs to the library that leaves. The start of the application asks for the
                // reading, the import and the export again if nothing was replaced.
                work.cancelAllWork().await()
                document.forgetAll()
                try {
                    withContext(Dispatchers.IO) { swap.request() }
                } catch (e: IOException) {
                    Log.w(TAG, "Library not replaced: ${e.javaClass.simpleName}")
                    journal.fail(BackupError.WRITE_FAILED)
                }
                restarter.restart()
            }

        override suspend fun cancel() =
            request {
                val current = journal.current() ?: return@request
                if (current.state.isActive || current.state is BackupState.Ready) {
                    journal.replace(null)
                    work.cancelUniqueWork(WORK_NAME)
                    // Waits for the end of the work, which could otherwise still write.
                    runner.clean()
                    if (current.state is BackupState.Saving) document.delete(current.uri)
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

        override suspend fun openRestored() {
            if (swap.step() != Step.IN_PLACE) return
            swap.mark(Step.OPENING)
            try {
                library.checkOpening()
                swap.mark(Step.OPENED)
            } catch (e: CancellationException) {
                throw e
            } catch (expected: Exception) {
                // Whatever the reason, the former library is still there.
                Log.e(TAG, "Restored library refused: ${expected.javaClass.simpleName}")
                swap.mark(Step.REJECTED)
                restarter.restart()
            }
        }

        override suspend fun resume() =
            request {
                when (swap.step()) {
                    Step.OPENED -> journal.replace(BackupRequest(id = "", uri = "", BackupState.Restored))
                    Step.REVERTED -> journal.fail(BackupError.REVERTED)
                    else -> Unit
                }
                if (swap.step() != null) withContext(Dispatchers.IO) { swap.clear() }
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
