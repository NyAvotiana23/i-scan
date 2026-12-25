package com.iscan.core.backup

import com.iscan.core.model.BackupState
import kotlinx.coroutines.CancellationException

/** A running request, as seen by the code that reads or writes its file. */
internal class BackupTask(
    private val request: BackupRequest,
    private val journal: BackupJournal,
) {
    val uri = request.uri

    fun show(state: BackupState) = journal.show(request.id, state)

    /** Stops here if the request was cancelled. */
    suspend fun ensureWanted() {
        if (journal.current()?.id != request.id) throw CancellationException("Backup cancelled")
    }

    /** From here on, a failure leaves an incomplete file. If the request was cancelled, its file is deleted there. */
    suspend fun noteWriting() {
        if (!journal.markWriting(request.id)) throw CancellationException("Backup cancelled")
    }
}
