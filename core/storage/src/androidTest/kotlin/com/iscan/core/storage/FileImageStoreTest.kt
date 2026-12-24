package com.iscan.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ImageQuality
import com.iscan.core.model.ImageUri
import com.iscan.core.model.Outcome
import com.iscan.core.model.StorageError
import com.iscan.core.model.StoredImage
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FileImageStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folders = ImageFolders(context)
    private val store = FileImageStore(context, folders, ImageProcessor())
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
    fun keepsNothingWhenOneImageIsUnreadable() =
        runTest {
            val broken = File(sources, "b.jpg").apply { writeText("not an image") }

            val result = store.stage(listOf(uri(jpeg("a.jpg", 100, 100)), uri(broken)))
            val missing = store.stage(listOf(uri(File(sources, "missing.jpg"))))

            assertEquals(Outcome.Failure(StorageError.UNREADABLE_IMAGE), result)
            assertEquals(Outcome.Failure(StorageError.UNREADABLE_IMAGE), missing)
            assertEquals(0, fileCount())
        }

    @Test
    fun cleaningKeepsOnlyReferencedFiles() =
        runTest {
            val kept = save(jpeg("a.jpg", 100, 100)).single()
            save(jpeg("b.jpg", 100, 100))
            store.stage(listOf(uri(jpeg("c.jpg", 100, 100))))

            store.deleteAllExcept(setOf(kept.name))

            assertTrue(store.imageFile(kept.name).exists())
            assertTrue(store.thumbnailFile(kept.name).exists())
            assertEquals(2, fileCount())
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

    @Test
    fun measuresTheSpaceUsed() =
        runTest {
            val monitor = FileStorageMonitor(folders)
            assertEquals(0L, monitor.usedBytes())

            val image = save(jpeg("a.jpg", 100, 100)).single()

            val expected = store.imageFile(image.name).length() + store.thumbnailFile(image.name).length()
            assertEquals(expected, monitor.usedBytes())
            assertTrue(monitor.freeBytes() > 0)
        }

    private suspend fun save(vararg files: File): List<StoredImage> {
        val staged = (store.stage(files.map(::uri)) as Outcome.Success).value
        assertTrue(store.publish(staged))
        return staged
    }

    private fun assertReducedTo(
        width: Int,
        height: Int,
        result: Outcome<StoredImage, StorageError>,
    ) {
        val image = (result as Outcome.Success).value
        assertEquals(width to height, image.widthPx to image.heightPx)
    }

    private fun uri(file: File) = ImageUri(file.toUri().toString())

    private fun fileCount() = folders.all.sumOf { it.listFiles().orEmpty().size }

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
        val bitmap = createBitmap(width, height)
        val pixels = IntArray(width * height) { if (it % width < width / 2) Color.RED else Color.BLUE }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return File(sources, name).apply {
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }
    }
}
