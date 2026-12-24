package com.iscan.core.storage

import android.util.Log
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import java.io.FileNotFoundException
import java.io.IOException

private const val TAG = "ImageStore"

internal class UnreadableImageException : IOException("Not an image that this phone can read")

/** Runs [block] once the folders exist, and turns its failures into a reason that can be shown. */
internal inline fun ImageFolders.saving(block: () -> StoredImage): Outcome<StoredImage, StorageError> =
    try {
        if (!create()) throw IOException("Could not create the image folders")
        Outcome.Success(block())
    } catch (e: UnreadableImageException) {
        failure(e, StorageError.UNREADABLE_IMAGE)
    } catch (e: FileNotFoundException) {
        failure(e, StorageError.UNREADABLE_IMAGE)
    } catch (e: SecurityException) {
        // The temporary permission on the URI has expired.
        failure(e, StorageError.UNREADABLE_IMAGE)
    } catch (e: IOException) {
        failure(e, StorageError.WRITE_FAILED)
    }

internal fun ImageFolders.failure(
    cause: Exception,
    error: StorageError,
): Outcome<StoredImage, StorageError> {
    Log.w(TAG, "Image not saved", cause)
    val isFull = freeBytes() < ImageConfig.MIN_FREE_BYTES_FOR_COPY
    return Outcome.Failure(if (isFull) StorageError.NOT_ENOUGH_SPACE else error)
}
