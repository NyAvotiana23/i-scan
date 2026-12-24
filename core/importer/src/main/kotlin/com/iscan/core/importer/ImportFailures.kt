package com.iscan.core.importer

import android.os.StatFs
import android.util.Log
import com.iscan.core.model.Outcome
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "Importer"

/** A failure whose reason is already known. */
internal class ImportException(
    val error: ImportError,
    cause: Throwable? = null,
) : IOException(error.name, cause)

/**
 * Runs [block] on one file and turns its failures into a reason that can be shown.
 *
 * The file belongs to another application, which can send back any exception through Android, documented or
 * not. None of them may stop the rest of the batch.
 */
internal inline fun <T> importing(block: () -> T): Outcome<T, ImportError> =
    runCatching(block).fold({ Outcome.Success(it) }) { cause ->
        when (cause) {
            // Only the end of this coroutine: `OperationCanceledException`, from the other application, is a failure.
            is CancellationException -> throw cause

            is ImportException -> failure(cause, cause.error)

            // Decoded sizes are bounded, but the phone may have almost nothing left.
            is OutOfMemoryError -> failure(cause, ImportError.NOT_ENOUGH_MEMORY)

            is Exception -> failure(cause, ImportError.UNREADABLE)

            else -> throw cause
        }
    }

/** Explains a failed write in [folder], or uses [otherwise] when the phone is not full. */
internal fun writeFailure(
    folder: File,
    cause: IOException,
    otherwise: ImportError,
): ImportException {
    val isFull = StatFs(folder.path).availableBytes < ImportConfig.MIN_FREE_BYTES
    return ImportException(if (isFull) ImportError.NOT_ENOUGH_SPACE else otherwise, cause)
}

internal fun failure(
    cause: Throwable,
    error: ImportError,
): Outcome.Failure<ImportError> {
    // Only the kind of failure: its message could contain the name of a file.
    Log.w(TAG, "File not imported: $error, ${cause.javaClass.simpleName}")
    return Outcome.Failure(error)
}
