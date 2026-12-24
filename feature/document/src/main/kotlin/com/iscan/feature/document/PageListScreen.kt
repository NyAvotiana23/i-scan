package com.iscan.feature.document

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Document
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.Thumbnail
import com.iscan.core.ui.R as UiR

private val PAGE_MIN_WIDTH = 104.dp

// Portrait A4, the usual shape of a page.
private const val PAGE_RATIO = 0.707f

/** Every page of a book. A tap opens the page. */
@Composable
internal fun PageListScreen(
    document: Document,
    onBack: () -> Unit,
    onPage: (partId: Long) -> Unit,
    onContinue: () -> Unit,
    menu: @Composable () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(document.title(), onBack, subtitle = document.subtitle(), actions = { menu() }) },
        bottomBar = {
            BottomActions {
                PrimaryAction(
                    text = stringResource(R.string.document_continue_book),
                    onClick = onContinue,
                    icon = UiR.drawable.ui_document_scanner,
                )
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(PAGE_MIN_WIDTH),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(document.parts, key = { it.id }) { part ->
                Column(
                    modifier =
                        Modifier
                            .clip(MaterialTheme.shapes.small)
                            .clickable(onClickLabel = stringResource(R.string.document_open_page)) { onPage(part.id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Thumbnail(
                        file = part.images.firstOrNull()?.thumbnail,
                        modifier = Modifier.fillMaxWidth().aspectRatio(PAGE_RATIO),
                    )
                    Text(
                        text = document.partName(part),
                        modifier = Modifier.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
