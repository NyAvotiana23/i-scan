package com.iscan.core.importer

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import com.iscan.core.model.Outcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Draws small PDF pages for a preview. Belongs to the screen that shows them, which closes it. */
class PdfThumbnails(
    context: Context,
) : AutoCloseable {
    private val session = PdfSession(context.applicationContext)

    // Android can only draw one PDF page at a time.
    private val drawing = Mutex()
    private val isClosed = AtomicBoolean(false)
    private val cache =
        object : LruCache<SourcePage, Bitmap>(ImportConfig.THUMBNAIL_CACHE_BYTES) {
            override fun sizeOf(
                key: SourcePage,
                value: Bitmap,
            ): Int = value.allocationByteCount
        }

    fun cached(page: SourcePage): Bitmap? = cache[page]

    /** Returns null if the page cannot be drawn. A row that leaves the screen cancels its request. */
    suspend fun load(
        page: SourcePage,
        longSidePx: Int,
    ): Bitmap? =
        cached(page) ?: withContext(Dispatchers.IO) {
            val result =
                drawing.withLock {
                    if (isClosed.get()) return@withLock null
                    importing {
                        // A long batch would otherwise end with every file open.
                        session.keepOnly { it == page.file.uri }
                        session.open(page.file.uri).renderPage(page.index, longSidePx)
                    }
                }
            closeIfIdle()
            (result as? Outcome.Success)?.value?.also { cache.put(page, it) }
        }

    override fun close() {
        isClosed.set(true)
        closeIfIdle()
    }

    /** Never waits: a page being drawn closes the file itself when it is done. */
    private fun closeIfIdle() {
        if (isClosed.get() && drawing.tryLock()) {
            session.close()
            drawing.unlock()
        }
    }
}
