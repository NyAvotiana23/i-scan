package com.iscan.core.storage

import android.content.ContentResolver
import android.content.Context
import android.content.pm.ProviderInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.BatchChange
import com.iscan.core.model.BatchId
import com.iscan.core.model.BatchImage
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ImageBatch
import com.iscan.core.model.PreparedBatch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import kotlin.math.abs

/** Images that come from anywhere: imported files, other applications. */
@RunWith(AndroidJUnit4::class)
class BatchPreparerTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folders = ImageFolders(context)
    private val sources = File(context.cacheDir, "foreign")

    @Before
    fun setUp() {
        cleanUp()
        sources.mkdirs()
        folders.create()
    }

    @After
    fun cleanUp() {
        (folders.all + sources).forEach { it.deleteRecursively() }
    }

    private fun preparer(resolver: ContentResolver = context.contentResolver) =
        BatchPreparer(resolver, folders, ImageProcessor())

    private fun batch(vararg uris: String) =
        ImageBatch(
            id = BatchId.random(),
            createdAtMillis = 1,
            change = BatchChange.AddParts(documentId = 1),
            source = DocumentSource.IMPORT,
            images = uris.map { BatchImage(it, "${UUID.randomUUID()}.jpg") },
        )

    private fun png(
        name: String,
        bitmap: Bitmap,
    ): String {
        val file = File(sources, name)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.toUri().toString()
    }

    private suspend fun prepare(batch: ImageBatch): PreparedBatch = preparer().prepare(batch) { _, _ -> }

    /** One colour per quarter: a band lost or misplaced would show. */
    @Test
    fun aLargeImageReadInBandsKeepsItsContent() =
        runTest {
            val bitmap = createBitmap(5_600, 4_000)
            val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE)
            val canvas = Canvas(bitmap)
            colors.forEachIndexed { index, color ->
                val top = index * 1_000f
                canvas.drawRect(0f, top, 5_600f, top + 1_000f, Paint().apply { this.color = color })
            }
            val batch = batch(png("large.png", bitmap))

            prepare(batch)

            val ready = BatchFolder(folders, batch.id).ready(batch.images.single().name)
            val saved = BitmapFactory.decodeFile(ready.path)
            assertTrue(saved.width > 3_000)
            colors.forEachIndexed { index, color ->
                assertClose(color, saved[saved.width / 2, saved.height * (2 * index + 1) / 8])
            }
        }

    @Test
    fun anyExceptionOfTheOtherApplicationOnlyLosesItsImage() =
        runTest {
            val provider =
                FailingProvider().apply {
                    attachInfo(
                        context,
                        ProviderInfo().apply { authority = "failing" },
                    )
                }

            val prepared =
                preparer(ContentResolver.wrap(provider)).prepare(batch("content://failing/a.jpg")) { _, _ -> }

            assertEquals(listOf(1), prepared.missingImages)
        }

    @Test
    fun everyCopyAndConversionIsReported() =
        runTest {
            val small = createBitmap(100, 50)
            val batch = batch(png("a.png", small), png("b.png", small))
            val steps = mutableListOf<Pair<Int, Boolean>>()

            repeat(2) { preparer().prepare(batch) { done, isNew -> steps += done to isNew } }

            assertEquals((1..4).map { it to true } + (1..4).map { it to false }, steps)
        }

    private fun assertClose(
        expected: Int,
        actual: Int,
    ) {
        val distance =
            listOf(Color::red, Color::green, Color::blue).maxOf { channel -> abs(channel(expected) - channel(actual)) }
        assertTrue("Expected ${Integer.toHexString(expected)}, was ${Integer.toHexString(actual)}", distance < 30)
    }
}
