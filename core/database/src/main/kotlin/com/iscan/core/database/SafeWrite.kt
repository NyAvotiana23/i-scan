package com.iscan.core.database

import android.database.SQLException
import android.util.Log
import androidx.room3.withWriteTransaction
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError

private const val TAG = "SafeWrite"

/** Start of the message of the SQLite driver for `SQLITE_FULL`: the exception has no code of its own. */
private const val FULL_MESSAGE = "Error code: 13,"

/** Runs [block] in a transaction. A failure of SQLite cancels it and is given to [onFailure]. */
internal suspend fun <T, E> IScanDatabase.writeSafely(
    onFailure: (StorageError) -> E,
    block: suspend () -> Outcome<T, E>,
): Outcome<T, E> =
    try {
        withWriteTransaction { block() }
    } catch (e: SQLException) {
        // Only the kind of failure: its message could contain what is being saved.
        Log.w(TAG, "Transaction cancelled: ${e.javaClass.simpleName}")
        Outcome.Failure(onFailure(if (e.isFullPhone()) StorageError.NOT_ENOUGH_SPACE else StorageError.WRITE_FAILED))
    }

internal fun SQLException.isFullPhone(): Boolean = message.orEmpty().startsWith(FULL_MESSAGE)
