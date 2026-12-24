package com.iscan.core.importer

import android.content.Context
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.Outcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfThumbnailsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun pagesAreDrawnSmallThenKept() =
        runTest {
            val pdf = File(context.cacheDir, "thumbnails.pdf").writePdf(listOf(Color.RED, Color.BLUE))
            val file = (ContentImportFileReader(context).read(listOf(pdf.uri)).first() as Outcome.Success).value
            val thumbnails = PdfThumbnails(context)

            val second = checkNotNull(thumbnails.load(file.pages[1], longSidePx = 200))

            assertEquals(200, second.height)
            assertTrue(isClose(Color.BLUE, second.getPixel(second.width / 2, 100)))
            assertSame(second, thumbnails.load(file.pages[1], longSidePx = 200))

            thumbnails.close()
            assertNull(thumbnails.load(file.pages[0], longSidePx = 200))
            pdf.delete()
        }
}
