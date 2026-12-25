package com.iscan.core.backup

import android.database.SQLException
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupState
import com.iscan.core.model.isActive
import com.iscan.core.storage.deleteOrLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "BackupRunner"

/** Runs the request of the journal from its beginning to its result. */
@Singleton
internal class BackupRunner
    @Inject
    constructor(
        private val journal: BackupJournal,
        private val saver: LibrarySaver,
        private val checker: BackupChecker,
        private val document: BackupDocument,
        private val swap: LibrarySwap,
        private val workspace: BackupWorkspace,
    ) {
        /** A cancelled request may still be deleting its files when the next one starts. */
        private val running = Mutex()

        /** Does nothing without a request. Safe to call again after an interruption: it starts from the beginning. */
        suspend fun run() =
            running.withLock {
                val request = journal.current()?.takeIf { it.state.isActive } ?: return@withLock
                withContext(Dispatchers.IO) {
                    val isSaving = request.state is BackupState.Saving
                    val end =
                        attempt(isSaving) {
                            val show = { state: BackupState -> journal.show(request.id, state) }
                            if (isSaving) saver.save(request.uri, show) else checker.check(request.uri, show)
                        }
                    end(request, end)
                }
            }

        /** Ends the request that Android keeps stopping. */
        suspend fun giveUp() =
            running.withLock {
                val request = journal.current()?.takeIf { it.state.isActive } ?: return@withLock
                end(request, BackupState.Failed(BackupError.INTERRUPTED))
            }

        private suspend fun end(
            request: BackupRequest,
            end: BackupState,
        ) {
            if (end is BackupState.Failed) {
                if (request.state is BackupState.Saving) document.delete(request.uri)
                discard()
            }
            document.forget(request.uri)
            // Cancelled in the meantime: what is ready is of no use.
            if (!journal.end(request.id, end)) discard()
        }

        /** Deletes the files that no request needs any more. */
        suspend fun clean() =
            running.withLock {
                val state = journal.current()?.state
                if (state?.isActive != true && state !is BackupState.Ready) discard()
            }

        private fun discard() {
            workspace.folder.deleteOrLog()
            // Once the user has confirmed, the prepared library belongs to the next start.
            if (swap.step() == null) swap.clear()
        }
    }

/** Turns the failures of a request into what the user is told. */
private inline fun attempt(
    isSaving: Boolean,
    block: () -> BackupState,
): BackupState =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: RefusedBackupException) {
        failure(e, e.error)
    } catch (e: IOException) {
        val error = if (isSaving) BackupError.WRITE_FAILED else BackupError.READ_FAILED
        failure(e, if (e.isFullPhone()) BackupError.NOT_ENOUGH_SPACE else error)
    } catch (e: SQLException) {
        failure(e, BackupError.WRITE_FAILED)
    } catch (e: SecurityException) {
        // The permission given by the picker is gone.
        failure(e, if (isSaving) BackupError.WRITE_FAILED else BackupError.READ_FAILED)
    } catch (e: IllegalArgumentException) {
        // The address no longer leads to a document.
        failure(e, if (isSaving) BackupError.WRITE_FAILED else BackupError.READ_FAILED)
    }

private fun IOException.isFullPhone(): Boolean =
    generateSequence<Throwable>(this) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

private fun failure(
    cause: Exception,
    error: BackupError,
): BackupState {
    // Only the kind of failure: its message could contain the address of the file.
    Log.w(TAG, "$error: ${cause.javaClass.simpleName}")
    return BackupState.Failed(error)
}
