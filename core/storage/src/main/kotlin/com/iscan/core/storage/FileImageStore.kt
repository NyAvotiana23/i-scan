package com.iscan.core.storage

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.ImageStore
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "FileImageStore"

@Singleton
internal class FileImageStore
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val folders: ImageFolders,
        private val processor: ImageProcessor,
    ) : ImageStore {
        /** The cleaning at startup must not delete a file that is being reduced. */
        private val cleaning = Mutex()

        override suspend fun stage(images: List<ImageUri>): Outcome<List<StoredImage>, StorageError> =
            withContext(Dispatchers.IO) {
                val staged = mutableListOf<StoredImage>()
                var error: StorageError? = null
                for (image in images) {
                    val name = "${UUID.randomUUID()}.jpg"
                    when (val result = folders.saving { copy(image, name) }) {
                        is Outcome.Success -> {
                            staged += result.value
                        }

                        is Outcome.Failure -> {
                            error = result.error
                            deleteFiles(staged.map { it.name } + name)
                            break
                        }
                    }
                }
                if (error == null) Outcome.Success(staged) else Outcome.Failure(error)
            }

        override suspend fun publish(images: List<StoredImage>): Boolean =
            withContext(Dispatchers.IO) {
                images.all {
                    File(folders.stagedThumbnails, it.name).renameTo(thumbnailFile(it.name)) &&
                        File(folders.stagedImages, it.name).renameTo(imageFile(it.name))
                }
            }

        override suspend fun delete(names: Collection<String>) = withContext(Dispatchers.IO) { deleteFiles(names) }

        override suspend fun deleteAllExcept(referencedNames: Set<String>) =
            withContext(Dispatchers.IO) {
                cleaning.withLock {
                    val published = listOf(folders.images, folders.thumbnails).flatMap { it.files() }
                    val staged = listOf(folders.stagedImages, folders.stagedThumbnails).flatMap { it.files() }
                    (published.filter { it.name !in referencedNames } + staged).forEach { it.deleteOrLog() }
                }
            }

        override suspend fun reduce(
            name: String,
            quality: ImageQuality,
        ): Outcome<StoredImage, StorageError> =
            withContext(Dispatchers.IO) {
                cleaning.withLock { folders.saving { reducePublished(name, ImageConfig.reductionFor(quality)) } }
            }

        override fun imageFile(name: String): File = File(folders.images, name)

        override fun thumbnailFile(name: String): File = File(folders.thumbnails, name)

        private fun copy(
            image: ImageUri,
            name: String,
        ): StoredImage {
            val file = File(folders.stagedImages, name)
            val input = context.contentResolver.openInputStream(image.value.toUri()) ?: throw UnreadableImageException()
            input.use { source ->
                FileOutputStream(file).use { output ->
                    source.copyTo(output)
                    output.fd.sync()
                }
            }
            val size = processor.normalize(file)
            processor.writeScaled(
                source = file,
                target = File(folders.stagedThumbnails, name),
                maxSide = ImageConfig.THUMBNAIL_SIDE_PX,
                quality = ImageConfig.THUMBNAIL_JPEG_QUALITY,
            )
            return StoredImage(name, size.width, size.height)
        }

        private fun reducePublished(
            name: String,
            reduction: ImageConfig.Reduction?,
        ): StoredImage {
            val file = imageFile(name)
            var size = processor.sizeOf(file)
            if (reduction != null && size.fitIn(reduction.maxSidePx) != size) {
                // Written aside, then moved: an interruption leaves the original intact.
                val reduced = File(folders.stagedImages, name)
                size = processor.writeScaled(file, reduced, reduction.maxSidePx, reduction.jpegQuality)
                if (!reduced.renameTo(file)) throw IOException("Could not replace the image")
            }
            return StoredImage(name, size.width, size.height)
        }

        private fun deleteFiles(names: Collection<String>) =
            names.forEach { name -> folders.all.forEach { File(it, name).deleteOrLog() } }
    }

private fun File.files(): List<File> = listFiles().orEmpty().toList()

private fun File.deleteOrLog() {
    // A file left behind only takes space: the cleaning at startup tries again.
    if (exists() && !delete()) Log.w(TAG, "Could not delete $name")
}
