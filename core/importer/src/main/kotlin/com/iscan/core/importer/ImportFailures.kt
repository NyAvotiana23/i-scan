package com.iscan.core.importer

import android.util.Log
import com.iscan.core.model.Outcome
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
 * The file belongs to another application, which can send back most of the exceptions below through
 * Android. None of them may stop the rest of the batch.
 */
internal inline fun <T> importing(block: () -> T): Outcome<T, ImportError> =
    try {
        Outcome.Success(block())
    } catch (e: CancellationException) {
        // Must come first: it is an IllegalStateException.
        throw e
    } catch (e: ImportException) {
        failure(e, e.error)
    } catch (e: IOException) {
        failure(e, ImportError.UNREADABLE)
    } catch (e: SecurityException) {
        failure(e, ImportError.UNREADABLE)
    } catch (e: IllegalArgumentException) {
        failure(e, ImportError.UNREADABLE)
    } catch (e: IllegalStateException) {
        failure(e, ImportError.UNREADABLE)
    } catch (e: UnsupportedOperationException) {
        failure(e, ImportError.UNREADABLE)
    } catch (e: OutOfMemoryError) {
        // Decoded sizes are bounded, but the phone may have almost nothing left.
        failure(e, ImportError.NOT_ENOUGH_MEMORY)
    }

internal fun failure(
    cause: Throwable,
    error: ImportError,
): Outcome.Failure<ImportError> {
    // Only the kind of failure: its message could contain the name of a file.
    Log.w(TAG, "File not imported: $error, ${cause.javaClass.simpleName}")
    return Outcome.Failure(error)
}
