package com.iscan.core.database

import com.iscan.core.model.ImageQuality
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import java.io.File
import java.util.UUID

/** Real files, but no image processing: the content of a file is the address it came from. */
internal class TestImageStore(
    root: File,
) : ImageStore {
    private val staging = File(root, "staging").apply { mkdirs() }
    private val published = File(root, "published").apply { mkdirs() }

    var stageError: StorageError? = null

    /** Runs after the files are published and before the transaction. */
    var afterPublish: () -> Unit = {}

    val stagedFiles: List<String> get() = staging.list().orEmpty().toList()
    val publishedFiles: List<String> get() = published.list().orEmpty().toList()

    fun origins(names: List<String>): List<String> = names.map { imageFile(it).readText() }

    override suspend fun stage(images: List<ImageUri>): Outcome<List<StoredImage>, StorageError> {
        stageError?.let { return Outcome.Failure(it) }
        return Outcome.Success(
            images.map { image ->
                val name = UUID.randomUUID().toString()
                File(staging, name).writeText(image.value)
                StoredImage(name, widthPx = 2_100, heightPx = 2_970)
            },
        )
    }

    override suspend fun publish(images: List<StoredImage>): Boolean {
        val isDone = images.all { File(staging, it.name).renameTo(imageFile(it.name)) }
        afterPublish()
        return isDone
    }

    override suspend fun delete(names: Collection<String>) =
        names.forEach { name -> listOf(staging, published).forEach { File(it, name).delete() } }

    override suspend fun deleteAllExcept(referencedNames: Set<String>) =
        delete(stagedFiles + publishedFiles.filter { it !in referencedNames })

    override suspend fun reduce(
        name: String,
        quality: ImageQuality,
    ): Outcome<StoredImage, StorageError> = error("Not used by the repositories")

    override fun imageFile(name: String): File = File(published, name)

    override fun thumbnailFile(name: String): File = File(published, name)
}
