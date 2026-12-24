package com.iscan.core.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The real engine, with the models shipped in the application. */
@RunWith(AndroidJUnit4::class)
class MlKitRecognitionEngineTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val engine = MlKitRecognitionEngine(context)

    private fun image(vararg lines: String): File {
        val bitmap = createBitmap(width = 1_600, height = 1_000)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 90f }
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            lines.forEachIndexed { index, line -> drawText(line, 100f, 200f + index * 400f, paint) }
        }
        return File(context.cacheDir, "engine-test.jpg").also { file ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
    }

    @Test
    fun readsTheLinesFromTopToBottomWithTheirPosition() =
        runBlocking {
            val text = engine.read(image("Boulangerie Martin", "01 23 45 67 89")).text

            assertEquals("Boulangerie Martin\n01 23 45 67 89", text.text)
            text.lines.forEach { line ->
                assertTrue("${line.box}", line.box.x in 0f..0.2f && line.box.width > 0f && line.box.height > 0f)
                assertTrue("${line.confidence}", line.confidence?.let { it in 0f..1f } ?: true)
            }
            assertTrue(text.lines[0].box.y < text.lines[1].box.y)
        }

    @Test
    fun aBlankImageHasNoText() =
        runBlocking {
            val reading = engine.read(image())

            assertEquals("", reading.text.text)
            assertTrue(reading.codes.isEmpty())
        }

    @Test
    fun aDamagedFileIsAnExpectedFailure() {
        val file = File(context.cacheDir, "damaged.jpg").apply { writeText("not an image") }

        assertThrows(RecognitionException::class.java) { runBlocking { engine.read(file) } }
    }
}
