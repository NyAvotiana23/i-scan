package com.iscan.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

private val BORDER = 1.dp

/** Small image of a face or page. Decorative by default: the text next to it already names the document. */
@Composable
fun Thumbnail(
    file: File?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    ThumbnailFrame(modifier) {
        AsyncImage(
            model = file,
            contentDescription = contentDescription,
            contentScale = contentScale,
            // The name is most often at the top left: that is what a crop must keep.
            alignment = if (contentScale == ContentScale.Crop) Alignment.TopStart else Alignment.Center,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Border and background of a small image, visible before the image is ready. */
@Composable
fun ThumbnailFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.small
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(BORDER, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
