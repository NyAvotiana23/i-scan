package com.iscan.core.storage

import android.util.Log
import com.iscan.core.model.BatchId
import com.iscan.core.model.ImageBatch
import kotlinx.serialization.json.Json
import java.io.File

private const val TAG = "BatchFolder"

private val json = Json { ignoreUnknownKeys = true }

/**
 * Working files of one batch: `staging/<batch>/`.
 *
 * The manifest is written before the first copy. A folder that has one can always be finished: each image is
 * raw, ready or published, and moves to the next state with a single file move.
 */
internal class BatchFolder(
    val folder: File,
) {
    private val manifest = File(folder, "manifest.json")
    private val attempts = File(folder, "attempts")

    constructor(folders: ImageFolders, id: BatchId) : this(File(folders.staging, id.value))

    fun hasManifest(): Boolean = manifest.exists()

    /** Returns null without a manifest, or when another version of the application wrote it. */
    fun read(): ImageBatch? =
        try {
            if (manifest.exists()) json.decodeFromString<ImageBatch>(manifest.readText()) else null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Unreadable manifest: ${e.javaClass.simpleName}")
            null
        }

    /** Writes the manifest, or reads it when the batch had already started. */
    fun describe(batch: ImageBatch): ImageBatch {
        folder.createFolder()
        val started = read()
        if (started == null) {
            manifest.writeAtomically { it.write(json.encodeToString(batch).toByteArray()) }
            folder.sync()
            folder.parentFile?.sync()
            return batch
        }
        // The names must not change, but the caller may know more recent addresses.
        val uris = batch.images.map { it.uri }
        return started.copy(
            images = started.images.mapIndexed { i, image -> image.copy(uri = uris.getOrElse(i) { image.uri }) },
        )
    }

    fun recordAttempt(): Int {
        attempts.appendBytes(byteArrayOf(0))
        return attempts.length().toInt()
    }

    fun delete() {
        // First, so that a half deleted folder is never taken for a batch to finish.
        manifest.deleteOrLog()
        folder.deleteOrLog()
    }

    /** Exact copy of the image received. */
    fun raw(name: String) = File(folder, "raw-$name")

    /** The image as it will be published; its thumbnail exists when it does. */
    fun ready(name: String) = File(folder, "ready-$name")

    fun thumbnail(name: String) = File(folder, "thumbnail-$name")
}
