package com.iscan.feature.importer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.iscan.core.importer.ImportFormat
import com.iscan.core.importer.PdfThumbnails
import com.iscan.core.importer.SourcePage
import com.iscan.core.ui.ThumbnailFrame

internal val THUMBNAIL_SIZE = 64.dp

// The frame is square and the page is cropped to fill it: a page twice as high as wide stays sharp.
private const val PAGE_RATIO = 2

/** Given by [rememberPdfThumbnails], so that rows do not have to hand it down. */
internal val LocalPdfThumbnails = staticCompositionLocalOf<PdfThumbnails?> { null }

/** PDF files stay open as long as the calling screen is displayed. */
@Composable
internal fun rememberPdfThumbnails(): PdfThumbnails {
    val context = LocalContext.current
    val thumbnails = remember(context) { PdfThumbnails(context) }
    DisposableEffect(thumbnails) { onDispose { thumbnails.close() } }
    return thumbnails
}

/** Image or PDF page not imported yet. Decorative: the text next to it names the file. */
@Composable
internal fun PageThumbnail(
    page: SourcePage,
    modifier: Modifier = Modifier,
    size: Dp = THUMBNAIL_SIZE,
) {
    ThumbnailFrame(modifier) {
        if (page.file.format == ImportFormat.PDF) {
            PdfPageImage(page, size)
        } else {
            AsyncImage(
                model = page.file.uri.value,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopStart,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PdfPageImage(
    page: SourcePage,
    size: Dp,
) {
    val thumbnails = LocalPdfThumbnails.current ?: return
    val longSide = with(LocalDensity.current) { size.roundToPx() } * PAGE_RATIO
    val bitmap by produceState<Bitmap?>(thumbnails.cached(page), page, thumbnails) {
        value = thumbnails.load(page, longSide)
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            alignment = Alignment.TopStart,
            contentScale = ContentScale.Crop,
        )
    }
}
