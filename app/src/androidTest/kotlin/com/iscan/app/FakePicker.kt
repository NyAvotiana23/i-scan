package com.iscan.app

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.iscan.core.model.ScanResult
import org.junit.rules.ExternalResource
import java.io.File

/** Answers for the file picker of Android, which a test cannot drive. */
class FakePicker : ExternalResource() {
    var files: List<File> = emptyList()

    private val monitor =
        object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if (intent.action == Intent.ACTION_OPEN_DOCUMENT) answer() else null
        }

    override fun before() = InstrumentationRegistry.getInstrumentation().addMonitor(monitor)

    override fun after() = InstrumentationRegistry.getInstrumentation().removeMonitor(monitor)

    private fun answer(): Instrumentation.ActivityResult {
        val items = files.map { ClipData.Item(Uri.fromFile(it)) }
        val clip = ClipData("files", arrayOf("*/*"), items.first())
        items.drop(1).forEach(clip::addItem)
        return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().apply { clipData = clip })
    }
}

/** Draws one image per page, named `scan 1.jpg`, `scan 2.jpg`… */
fun Context.filesOf(vararg pages: SamplePage): List<File> {
    val scanned = scanOf(*pages) as ScanResult.Scanned
    return scanned.images.mapIndexed { index, image ->
        File(cacheDir, "scan ${index + 1}.jpg").also { target ->
            target.delete()
            check(File(checkNotNull(Uri.parse(image.value).path)).renameTo(target))
        }
    }
}
