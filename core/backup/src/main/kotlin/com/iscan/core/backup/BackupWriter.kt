package com.iscan.core.backup

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Everything a backup contains. */
internal class BackupSource(
    val database: File,
    val settings: File,
    val images: List<File>,
    val thumbnails: List<File>,
    /** Without its files, which are only known at the end. */
    val manifest: BackupManifest,
) {
    val totalBytes: Long
        get() = (images + thumbnails + database + settings).sumOf { it.length() }
}

/** Writes a backup from its first to its last byte, so that it can go anywhere. Leaves [target] open. */
internal class BackupWriter(
    target: OutputStream,
    private val onProgress: (Float) -> Unit,
) {
    private val zip = ZipOutputStream(target)
    private val files = mutableListOf<BackupFile>()
    private var done = 0L
    private var total = 1L

    suspend fun write(source: BackupSource): BackupManifest {
        // Never write a file that could not be read again.
        if (source.images.size + source.thumbnails.size + 2 > MAX_ENTRIES) throw IOException("Too many files")
        total = source.totalBytes.coerceAtLeast(1)
        add(DATABASE_ENTRY, source.database)
        if (source.settings.exists()) add(SETTINGS_ENTRY, source.settings)
        // Compressing a JPEG again costs time and saves nothing.
        zip.setLevel(Deflater.NO_COMPRESSION)
        val missing = source.images.filterNot { addIfPresent("$IMAGES/${it.name}", it) }
        source.thumbnails.forEach { addIfPresent("$THUMBNAILS/${it.name}", it) }
        zip.setLevel(Deflater.DEFAULT_COMPRESSION)
        val manifest = source.manifest.copy(files = files, missingImages = missing.map { it.name })
        zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
        zip.write(manifestJson.encodeToString(manifest).toByteArray())
        zip.closeEntry()
        zip.finish()
        zip.flush()
        return manifest
    }

    /** One lost image must not prevent from saving the others. */
    private suspend fun addIfPresent(
        path: String,
        file: File,
    ): Boolean {
        if (!file.exists()) return false
        add(path, file)
        return true
    }

    private suspend fun add(
        path: String,
        file: File,
    ) {
        if (!file.exists()) throw FileNotFoundException("A file of the library is missing")
        file.inputStream().use { input ->
            zip.putNextEntry(ZipEntry(path))
            val (size, sha256) =
                input.copyTo(zip) {
                    done += it
                    onProgress((done.toFloat() / total).coerceAtMost(1f))
                }
            zip.closeEntry()
            files += BackupFile(path, size, sha256)
        }
    }
}
