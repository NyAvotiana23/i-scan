package com.iscan.core.backup

import com.iscan.core.model.BackupError
import com.iscan.core.model.BackupSummary
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Raise it when an older application could no longer read the file. */
internal const val FORMAT_VERSION = 1

internal const val DATABASE_ENTRY = "i-scan.db"
internal const val SETTINGS_ENTRY = "settings.preferences_pb"
internal const val MANIFEST_ENTRY = "manifest.json"
internal const val IMAGES = "images"
internal const val THUMBNAILS = "thumbnails"

private const val COPY_BUFFER_BYTES = 64 * 1024

/** A later version of the format may add something here without raising [FORMAT_VERSION]. */
internal val manifestJson = Json { ignoreUnknownKeys = true }

/** Last entry of the ZIP: a file cut before its end has none. Written to disk: never rename a property. */
@Serializable
internal data class BackupManifest(
    val format: Int,
    val schema: Int,
    val appVersion: String,
    val createdAtMillis: Long,
    val documentCount: Int,
    val files: List<BackupFile>,
    /** Images mentioned by the database whose file was already lost. */
    val missingImages: List<String> = emptyList(),
)

@Serializable
internal data class BackupFile(
    val path: String,
    val size: Long,
    val sha256: String,
)

/** The file cannot be restored. */
internal class RefusedBackupException(
    val error: BackupError,
) : Exception("Backup refused: $error")

/** Copies until the end of [input] and returns the size and the fingerprint of what went by. */
internal suspend fun InputStream.copyTo(
    output: OutputStream,
    onCopied: (Int) -> Unit,
): Pair<Long, String> {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var size = 0L
    var read = read(buffer)
    while (read >= 0) {
        currentCoroutineContext().ensureActive()
        output.write(buffer, 0, read)
        digest.update(buffer, 0, read)
        size += read
        onCopied(read)
        read = read(buffer)
    }
    return size to digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun BackupManifest.toSummary() =
    BackupSummary(
        createdAtMillis = createdAtMillis,
        documentCount = documentCount,
        imageCount = files.count { it.path.startsWith("$IMAGES/") },
        missingImageCount = missingImages.size,
    )
