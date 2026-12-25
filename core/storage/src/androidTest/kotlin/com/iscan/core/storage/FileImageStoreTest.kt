package com.iscan.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.BatchChange
import com.iscan.core.model.BatchId
import com.iscan.core.model.BatchImage
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.Outcome
import com.iscan.core.model.PreparedBatch
import com.iscan.core.model.StagingFailure
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FileImageStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folders = ImageFolders(context)
    private val store = FileImageStore(context)
    private val sources = File(context.cacheDir, "sources")

    @Before
    fun setUp() {
        cleanUp()
        sources.mkdirs()
    }

    @After
    fun cleanUp() {
        (folders.all + sources).forEach { it.deleteRecursively() }
    }

    @Test
    fun keepsTheBytesOfAnUprightJpegAndLeavesTheSourceAlone() =
        runTest {
            val source = jpeg("a.jpg", 1_200, 900)
            val before = source.readBytes()

            val image = save(source).single()

            assertEquals(1_200 to 900, image.widthPx to image.heightPx)
            assertArrayEquals(before, store.imageFile(image.name).readBytes())
            assertArrayEquals(before, source.readBytes())
        }

    @Test
    fun makesAThumbnailOf400Pixels() =
        runTest {
            val image = save(jpeg("a.jpg", 1_200, 900)).single()

            assertEquals(400 to 300, sizeOf(store.thumbnailFile(image.name)))
        }

    @Test
    fun turnsThePixelsOfARotatedImage() =
        runTest {
            val source = jpeg("a.jpg", 800, 400)
            exif(source) { setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}") }

            val image = save(source).single()

            val file = store.imageFile(image.name)
            val bitmap = BitmapFactory.decodeFile(file.path)
            assertEquals(400 to 800, bitmap.width to bitmap.height)
            assertEquals(400 to 800, image.widthPx to image.heightPx)
            assertEquals(0, ExifInterface(file).rotationDegrees)
            // The left half was red: a clockwise quarter turn puts it at the top.
            assertTrue(Color.red(bitmap[200, 50]) > 200)
            assertTrue(Color.blue(bitmap[200, 750]) > 200)
        }

    @Test
    fun removesTheLocation() =
        runTest {
            val source = jpeg("a.jpg", 800, 400)
            exif(source) { setLatLong(48.85, 2.35) }

            val image = save(source).single()

            val saved = ExifInterface(store.imageFile(image.name))
            assertNull(saved.latLong)
            assertFalse(saved.hasAttribute(ExifInterface.TAG_GPS_LATITUDE_REF))
            assertTrue("The source must not change", ExifInterface(source).latLong != null)
        }

    @Test
    fun drawsATransparentPngOnWhite() =
        runTest {
            val source = File(sources, "a.png")
            source.outputStream().use { createBitmap(50, 50).compress(Bitmap.CompressFormat.PNG, 100, it) }

            val image = save(source).single()

            assertEquals(Color.WHITE, BitmapFactory.decodeFile(store.imageFile(image.name).path)[25, 25])
        }

    @Test
    fun oneUnreadableImageDoesNotLoseTheOthers() =
        runTest {
            val broken = File(sources, "b.jpg").apply { writeText("not an image") }
            val missing = File(sources, "missing.jpg")

            val prepared = prepare(batch(jpeg("a.jpg", 100, 50), broken, missing, jpeg("c.jpg", 200, 50)))

            assertEquals(listOf(2, 3), prepared.missingImages)
            assertEquals(listOf(100, 200), prepared.images.map { it.widthPx })
        }

    /** Whatever the state of each image, a second call must give the result that the first would have given. */
    @Test
    fun finishesABatchInterruptedAtAnyStep() =
        runTest {
            val batch = batch(jpeg("a.jpg", 100, 50), jpeg("b.jpg", 200, 50), jpeg("c.jpg", 300, 50))
            val expected = prepare(batch).images
            val (published, ready, raw) = batch.images.map { it.name }
            val folder = BatchFolder(folders, batch.id)
            folder.thumbnail(published).renameTo(store.thumbnailFile(published))
            folder.ready(published).renameTo(store.imageFile(published))
            folder.ready(raw).renameTo(folder.raw(raw))
            folder.thumbnail(raw).delete()
            sources.deleteRecursively()
            assertTrue(folder.ready(ready).exists())

            val resumed = FileImageStore(context)
            val again =
                resumed
                    .stagedBatches()
                    .single()
                    .batch
                    .let { checkNotNull(it) }
            val prepared = (resumed.prepare(again) as Outcome.Success).value

            assertEquals(expected, prepared.images)
            assertTrue(resumed.publish(prepared))
            expected.forEach {
                assertTrue(store.imageFile(it.name).exists())
                assertTrue(store.thumbnailFile(it.name).exists())
            }
            resumed.forget(batch.id, keepImages = true)
            assertTrue(resumed.stagedBatches().isEmpty())
        }

    /** Publishing an image takes two moves: the process can end between them. */
    @Test
    fun finishesAPublicationStoppedBetweenTheImageAndItsThumbnail() =
        runTest {
            val batch = batch(jpeg("a.jpg", 100, 50), jpeg("b.jpg", 200, 50))
            prepare(batch)
            val (first, second) = batch.images.map { it.name }
            val folder = BatchFolder(folders, batch.id)
            folder.thumbnail(first).renameTo(store.thumbnailFile(first))
            // After a power cut, the disk may have kept the second move only.
            folder.ready(second).renameTo(store.imageFile(second))
            folder.thumbnail(second).delete()

            assertTrue(store.publish(prepare(batch)))

            batch.images.forEach {
                assertTrue(store.imageFile(it.name).exists())
                assertTrue(store.thumbnailFile(it.name).exists())
            }
        }

    /** The backup being written still needs the images of the documents deleted in the meantime. */
    @Test
    fun aDeletionWaitsForTheEndOfTheBackup() =
        runTest {
            val batch = batch(jpeg("a.jpg", 100, 50))
            assertTrue(store.publish(prepare(batch)))
            store.forget(batch.id, keepImages = false)
            val name = batch.images.single().name

            store.withoutDeletions {
                store.delete(listOf(name))
                store.clean(emptySet()) { false }
                assertTrue(store.imageFile(name).exists())
                assertTrue(store.thumbnailFile(name).exists())
            }

            assertFalse(store.imageFile(name).exists())
            assertFalse(store.thumbnailFile(name).exists())
        }

    @Test
    fun aGoodImageThatCannotBeDecodedIsTriedAgainThenSetAside() =
        runTest {
            val batch = batch(jpeg("a.jpg", 100, 50), jpeg("b.jpg", 200, 50))
            val bad = batch.images.first().name
            val failing =
                FileImageStore(
                    context,
                    ImageProcessor { path, options ->
                        if (path.endsWith(bad)) null else BitmapFactory.decodeFile(path, options)
                    },
                )

            val first = failing.prepare(batch)
            assertEquals(Outcome.Failure(StagingFailure(StorageError.OUT_OF_MEMORY, isKept = true)), first)
            val second = (failing.prepare(batch) as Outcome.Success).value
            assertEquals(listOf(1), second.missingImages)
            assertEquals(listOf(200), second.images.map { it.widthPx })

            assertTrue(failing.publish(second))
            failing.forget(batch.id, keepImages = true)
            assertEquals(listOf("raw-$bad"), folders.quarantine.children().map { it.name })
        }

    @Test
    fun aFailedWriteLeavesNothingBehind() {
        val target = File(sources, "a")

        assertThrows(IOException::class.java) { target.writeAtomically { throw IOException("full") } }

        assertTrue(sources.children().isEmpty())
    }

    @Test
    fun cleaningKeepsReferencedAndPendingImages() =
        runTest {
            val kept = save(jpeg("a.jpg", 100, 100)).single()
            val orphan = save(jpeg("b.jpg", 100, 100)).single()
            val pending = batch(jpeg("c.jpg", 100, 100))
            store.publish(prepare(pending))
            val active = BatchFolder(folders, BatchId("active")).folder.apply { mkdirs() }
            val abandoned = BatchFolder(folders, BatchId("abandoned")).folder.apply { mkdirs() }

            store.clean(setOf(kept.name)) { it.value == "active" }

            assertTrue(store.imageFile(kept.name).exists())
            assertTrue(store.imageFile(pending.images.single().name).exists())
            assertTrue(active.exists())
            assertFalse(abandoned.exists())
            assertFalse(store.imageFile(orphan.name).exists())
            assertFalse(store.thumbnailFile(orphan.name).exists())
            assertTrue("Kept for a few days", File(folders.quarantine, orphan.name).exists())
        }

    @Test
    fun theQuarantineEndsAfterAFewDays() =
        runTest {
            folders.create()
            val old = File(folders.quarantine, "old.jpg").apply { writeText("x") }
            old.setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(ImageConfig.QUARANTINE_DAYS + 1))
            val recent = File(folders.quarantine, "recent.jpg").apply { writeText("x") }

            store.clean(emptySet()) { false }

            assertFalse(old.exists())
            assertTrue(recent.exists())
        }

    /** Larger than what is decoded at once: upright, complete, and still above the size kept by a category. */
    @Test
    fun turnsAVeryLargeImageWithinTheMemoryLimit() =
        runTest {
            val source = jpeg("a.jpg", 6_000, 4_000)
            exif(source) { setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}") }

            val image = save(source).single()

            assertEquals(3_265 to 4_898, image.widthPx to image.heightPx)
            assertEquals(3_265 to 4_898, sizeOf(store.imageFile(image.name)))
        }

    @Test
    fun reducesOnlyWhenTheImageIsTooLarge() =
        runTest {
            val image = save(jpeg("a.jpg", 3_200, 1_600)).single()
            val original = store.imageFile(image.name).readBytes()

            store.reduce(image.name, ImageQuality.MAXIMUM)
            assertArrayEquals(original, store.imageFile(image.name).readBytes())

            assertReducedTo(3_000, 1_500, store.reduce(image.name, ImageQuality.STANDARD))
            assertEquals(3_000 to 1_500, sizeOf(store.imageFile(image.name)))

            val standard = store.imageFile(image.name).readBytes()
            store.reduce(image.name, ImageQuality.STANDARD)
            assertArrayEquals(standard, store.imageFile(image.name).readBytes())

            assertReducedTo(2_000, 1_000, store.reduce(image.name, ImageQuality.LIGHT))
        }

    /** Decoding by powers of two must not stop below the requested size. */
    @Test
    fun reducesALargePhotoToTheRequestedSize() =
        runTest {
            val image = save(jpeg("a.jpg", 5_472, 3_648)).single()

            assertReducedTo(3_000, 2_000, store.reduce(image.name, ImageQuality.STANDARD))
        }

    @Test
    fun measuresTheSpaceUsed() =
        runTest {
            val monitor = FileStorageMonitor(context)
            assertEquals(0L, monitor.usage().images)

            val image = save(jpeg("a.jpg", 100, 100)).single()

            val expected = store.imageFile(image.name).length() + store.thumbnailFile(image.name).length()
            assertEquals(expected, monitor.usage().images)

            val before = monitor.usage()
            File(context.cacheDir, "left-over").writeBytes(ByteArray(500))
            context.getDatabasePath("test.db").apply { parentFile?.mkdirs() }.writeBytes(ByteArray(300))
            val restored = File(context.filesDir, "restore").apply { mkdirs() }
            File(restored, "library").writeBytes(ByteArray(200))
            assertEquals(before.temporary + 700, monitor.usage().temporary)
            restored.deleteRecursively()
            assertEquals(before.database + 300, monitor.usage().database)
            assertTrue(monitor.freeBytes() > 0)
        }

    private suspend fun save(vararg files: File): List<StoredImage> {
        val prepared = prepare(batch(*files))
        assertTrue(store.publish(prepared))
        store.forget(prepared.batch.id, keepImages = true)
        return prepared.images
    }

    private suspend fun prepare(batch: ImageBatch): PreparedBatch = (store.prepare(batch) as Outcome.Success).value

    private fun batch(vararg files: File) =
        ImageBatch(
            id = BatchId.random(),
            createdAtMillis = 1,
            change = BatchChange.AddParts(documentId = 1),
            source = DocumentSource.SCAN,
            images = files.map { BatchImage(it.toUri().toString(), "${UUID.randomUUID()}.jpg") },
        )

    private fun assertReducedTo(
        width: Int,
        height: Int,
        result: Outcome<StoredImage, StorageError>,
    ) {
        val image = (result as Outcome.Success).value
        assertEquals(width to height, image.widthPx to image.heightPx)
    }

    private fun sizeOf(file: File) = BitmapFactory.decodeFile(file.path).let { it.width to it.height }

    private fun exif(
        file: File,
        change: ExifInterface.() -> Unit,
    ) = ExifInterface(file).run {
        change()
        saveAttributes()
    }

    /** Left half red, right half blue. */
    private fun jpeg(
        name: String,
        width: Int,
        height: Int,
    ): File {
        val bitmap = createBitmap(width, height, Bitmap.Config.RGB_565)
        val paint = Paint().apply { color = Color.RED }
        Canvas(bitmap).apply {
            drawColor(Color.BLUE)
            drawRect(0f, 0f, width / 2f, height.toFloat(), paint)
        }
        return File(sources, name).apply {
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
    }
}
