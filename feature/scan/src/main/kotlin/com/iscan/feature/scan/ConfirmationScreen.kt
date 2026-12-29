package com.iscan.feature.scan

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Document
import com.iscan.core.model.ImageUri
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.Part
import com.iscan.core.ui.AddFaceSheet
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.TagSuggestions
import com.iscan.core.ui.Thumbnail
import com.iscan.core.ui.documentLabel
import com.iscan.core.ui.R as UiR

private val THUMBNAIL_MIN_WIDTH = 136.dp
private const val THUMBNAIL_RATIO = 1.2f

internal class ConfirmationActions(
    val onNext: () -> Unit,
    /** Opens the detail, on one face or page when given. */
    val onOpen: (partId: Long?) -> Unit,
    val onCorrect: () -> Unit,
    val onFinish: () -> Unit,
    val onScanFaces: () -> Unit,
    val onImportFaces: (List<ImageUri>) -> Unit,
)

/**
 * Shown after each saved scan, and for a document opened from the library: one tap opens the scanner for the next one.
 *
 * @param title replaces « saved » when the document was not just scanned.
 */
@Composable
internal fun ConfirmationScreen(
    document: Document,
    missingImages: List<Int>,
    actions: ConfirmationActions,
    title: String? = null,
) {
    val isBook = document.category.settings.organization == Organization.PAGES
    var isAddingFace by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = actions.onFinish)
    Scaffold(
        bottomBar = {
            BottomActions {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SideAction(stringResource(R.string.scan_view), { actions.onOpen(null) }, Modifier.weight(1f))
                    SideAction(stringResource(R.string.scan_finish), actions.onFinish, Modifier.weight(1f))
                }
                PrimaryAction(
                    text = stringResource(if (isBook) R.string.scan_continue_book else R.string.scan_next),
                    onClick = actions.onNext,
                    icon = UiR.drawable.ui_document_scanner,
                )
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(THUMBNAIL_MIN_WIDTH),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            headerItems(document, missingImages, title, actions.onCorrect)
            items(document.parts, key = { it.id }) { part -> PartPreview(part, isBook) { actions.onOpen(part.id) } }
            // A book has its own button at the bottom.
            if (!isBook) item(key = "add") { AddFaceTile { isAddingFace = true } }
        }
    }
    if (isAddingFace) {
        AddFaceSheet(actions.onScanFaces, actions.onImportFaces, onDismiss = { isAddingFace = false })
    }
}

/** What is said about the document above its images, each over the whole width. */
private fun LazyGridScope.headerItems(
    document: Document,
    missingImages: List<Int>,
    title: String?,
    onCorrect: () -> Unit,
) {
    val isBook = document.category.settings.organization == Organization.PAGES
    item(span = { GridItemSpan(maxLineSpan) }) { ConfirmationHeader(document, isBook, title) }
    item(span = { GridItemSpan(maxLineSpan) }) { ReadLabel(document, onCorrect) }
    if (missingImages.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) { MissingImages(missingImages) }
    }
    item(span = { GridItemSpan(maxLineSpan) }) { TagSuggestions(document.id, Modifier.padding(bottom = 8.dp)) }
    item(span = { GridItemSpan(maxLineSpan) }) { DocumentCodes(document.id, Modifier.padding(bottom = 8.dp)) }
}

/** As large as the faces beside it, since it is where the next one will be. */
@Composable
private fun AddFaceTile(onClick: () -> Unit) {
    OutlinedCard(onClick, Modifier.fillMaxWidth().aspectRatio(THUMBNAIL_RATIO)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(UiR.drawable.ui_add), null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(UiR.string.ui_add_face), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ConfirmationHeader(
    document: Document,
    isBook: Boolean,
    title: String?,
) {
    val count = document.parts.size
    val plural = if (isBook) R.plurals.scan_saved_pages else R.plurals.scan_saved_faces
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .semantics(mergeDescendants = true) {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title ?: stringResource(R.string.scan_saved_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "${document.code} · ${pluralStringResource(plural, count, count)}",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Label read in the background, and the way to correct it once reading is over.
 *
 * It is above the images and always as high, so that the buttons at the bottom never move under the finger.
 */
@Composable
private fun ReadLabel(
    document: Document,
    onCorrect: () -> Unit,
) {
    val isRead = document.ocrStatus != OcrStatus.PENDING && document.ocrStatus != OcrStatus.RUNNING
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = documentLabel(document.label, document.ocrStatus),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        if (isRead) SideAction(stringResource(R.string.scan_correct), onCorrect)
    }
}

@Composable
private fun MissingImages(positions: List<Int>) {
    Text(
        text = pluralStringResource(R.plurals.scan_missing_images, positions.size, positions.joinToString()),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun PartPreview(
    part: Part,
    isBook: Boolean,
    onOpen: () -> Unit,
) {
    val fallback = stringResource(if (isBook) R.string.scan_page else R.string.scan_face, part.position)
    Column(
        modifier =
            Modifier.clickable(
                onClickLabel = stringResource(R.string.scan_open_part),
                role = Role.Button,
                onClick = onOpen,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Thumbnail(
            file = part.images.firstOrNull()?.thumbnail,
            modifier = Modifier.fillMaxWidth().aspectRatio(THUMBNAIL_RATIO),
            // Shows the edges: this is where a bad framing is noticed.
            contentScale = ContentScale.Fit,
        )
        Text(
            text = part.name ?: fallback,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SideAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp)) { Text(text) }
}
