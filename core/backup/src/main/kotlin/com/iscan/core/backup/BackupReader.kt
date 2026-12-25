package com.iscan.core.backup

import com.iscan.core.model.BackupError
import com.iscan.core.storage.createFolder
import com.iscan.core.storage.sync
import kotlinx.serialization.SerializationException
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

private val IMAGE_ENTRY = Regex("($IMAGES|$THUMBNAILS)/[A-Za-z0-9_-]{1,64}\\.jpg")

/** What must stay free, for the application and for the phone. */
internal const val RESERVED_BYTES = 100L * 1024 * 1024
private const val SPACE_CHECK_BYTES = 8L * 1024 * 1024

/** About 170 bytes of manifest for each: 75,000 images with their thumbnails fit in [MAX_MANIFEST_BYTES]. */
internal const val MAX_ENTRIES = 150_000

/** The manifest is read in memory. */
private const val MAX_MANIFEST_BYTES = 32L * 1024 * 1024
private const val MAX_SETTINGS_BYTES = 1024L * 1024

/**
 * The images are not compressed and a database shrinks about ten times: beyond this, the file is made to fill the
 * phone. The margin lets small files through.
 */
private const val MAX_RATIO = 60
private const val RATIO_MARGIN_BYTES = 8L * 1024 * 1024

/**
 * Extracts a file of unknown origin in [folder], which must be empty.
 *
 * Nothing it announces is trusted: only names of the exact expected form are written, what is written is counted
 * and measured here, and the result must be what the manifest describes, no more and no less.
 */
internal class BackupReader(
    private val folder: File,
    private val freeBytes: () -> Long,
    private val onRead: (Long) -> Unit = {},
) {
    private val extracted = mutableMapOf<String, BackupFile>()
    private var written = 0L
    private var nextSpaceCheck = 0L

    suspend fun extract(input: InputStream): BackupManifest {
        val source = CountingStream(input)
        val zip = ZipInputStream(source)
        var manifest: BackupManifest? = null
        try {
            var entry = zip.nextEntry
            while (entry != null) {
                // Nothing comes after the manifest.
                if (manifest != null) refuse(BackupError.DAMAGED)
                if (entry.name == MANIFEST_ENTRY) manifest = readManifest(zip, source) else extract(entry, zip, source)
                entry = zip.nextEntry
            }
        } catch (_: ZipException) {
            refuse(errorSoFar())
        } catch (_: EOFException) {
            refuse(errorSoFar())
        } catch (_: IllegalArgumentException) {
            // A name that is not text.
            refuse(errorSoFar())
        }
        return check(manifest ?: refuse(errorSoFar()))
    }

    /** A file that starts with something else was simply not the right one. */
    private fun errorSoFar() = if (extracted.isEmpty()) BackupError.NOT_A_BACKUP else BackupError.DAMAGED

    private suspend fun extract(
        entry: ZipEntry,
        zip: InputStream,
        source: CountingStream,
    ) {
        val name = entry.name
        val target = targetOf(name) ?: refuse(errorSoFar())
        if (name in extracted || extracted.size >= MAX_ENTRIES) refuse(BackupError.DAMAGED)
        target.parentFile?.createFolder()
        val limit = if (name == SETTINGS_ENTRY) MAX_SETTINGS_BYTES else Long.MAX_VALUE
        target.outputStream().use { output ->
            var size = 0L
            val (total, sha256) =
                zip.copyTo(output) {
                    size += it
                    if (size > limit) refuse(BackupError.DAMAGED)
                    count(it, source)
                }
            // The former library is deleted soon after: this one must survive a power cut.
            output.fd.sync()
            extracted[name] = BackupFile(name, total, sha256)
        }
    }

    /** Null for a name that a backup never contains, such as one that leads out of the folder. */
    private fun targetOf(name: String): File? =
        when {
            name == DATABASE_ENTRY -> File(folder, DATABASE_ENTRY)
            name == SETTINGS_ENTRY -> File(folder, SETTINGS_FILE)
            IMAGE_ENTRY.matches(name) -> File(folder, name)
            else -> null
        }

    private fun count(
        bytes: Int,
        source: CountingStream,
    ) {
        written += bytes
        onRead(source.count)
        if (written > RATIO_MARGIN_BYTES + source.count * MAX_RATIO) refuse(BackupError.DAMAGED)
        if (written >= nextSpaceCheck) {
            if (freeBytes() < RESERVED_BYTES) refuse(BackupError.NOT_ENOUGH_SPACE)
            nextSpaceCheck = written + SPACE_CHECK_BYTES
        }
    }

    private suspend fun readManifest(
        zip: InputStream,
        source: CountingStream,
    ): BackupManifest {
        val bytes = ByteArrayOutputStream()
        zip.copyTo(bytes) {
            val isTooLarge = bytes.size() > MAX_MANIFEST_BYTES
            val isBomb = bytes.size() > RATIO_MARGIN_BYTES + source.count * MAX_RATIO
            if (isTooLarge || isBomb) refuse(BackupError.DAMAGED)
        }
        return try {
            manifestJson.decodeFromString<BackupManifest>(bytes.toByteArray().decodeToString())
        } catch (_: SerializationException) {
            refuse(errorSoFar())
        }
    }

    private fun check(manifest: BackupManifest): BackupManifest {
        if (manifest.format > FORMAT_VERSION) refuse(BackupError.TOO_RECENT)
        val described = manifest.files.associateBy { it.path }
        val isComplete = DATABASE_ENTRY in extracted && described.size == manifest.files.size && described == extracted
        // The database may mention these names, which later become paths to read or to delete.
        val hasSafeNames = manifest.missingImages.all { IMAGE_ENTRY.matches("$IMAGES/$it") }
        if (!isComplete || !hasSafeNames) refuse(BackupError.DAMAGED)
        // The list of files of each folder must survive a power cut too.
        folder.walk().filter { it.isDirectory }.forEach { it.sync() }
        return manifest
    }
}

internal fun refuse(error: BackupError): Nothing = throw RefusedBackupException(error)

private class CountingStream(
    input: InputStream,
) : FilterInputStream(input) {
    var count = 0L
        private set

    override fun read(): Int = super.read().also { if (it >= 0) count++ }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int = super.read(buffer, offset, length).also { if (it > 0) count += it }
}
