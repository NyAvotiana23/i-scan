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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.Document
import com.iscan.core.model.Part
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.DocumentTags
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.Thumbnail
import com.iscan.core.ui.R as UiR

private val PAGE_MIN_WIDTH = 104.dp

// Portrait A4, the usual shape of a page.
private const val PAGE_RATIO = 0.707f

internal class PageListActions(
    val onBack: () -> Unit,
    val onPage: (partId: Long) -> Unit,
    val onContinue: () -> Unit,
)

/** Every page of a book. A tap opens the page. */
@Composable
internal fun PageListScreen(
    document: Document,
    models: ContentModels,
    actions: PageListActions,
    menu: @Composable () -> Unit,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val state by models.content.state.collectAsStateWithLifecycle()
    val unfinished by models.editor.unfinished.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { BackTopBar(document.title(), actions.onBack, subtitle = document.subtitle(), actions = { menu() }) },
        bottomBar = {
            BottomActions {
                PrimaryAction(
                    text = stringResource(R.string.document_continue_book),
                    onClick = actions.onContinue,
                    icon = UiR.drawable.ui_document_scanner,
                )
            }
        },
        snackbarHost = { MessageHost(models) },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(PAGE_MIN_WIDTH),
            modifier = Modifier.padding(padding).fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            unfinished?.let { target ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    UnfinishedNotice {
                        state.content?.partIdOf(target)?.let(actions.onPage)
                        models.editor.open(target)
                    }
                }
            }
            item(key = "tags", span = { GridItemSpan(maxLineSpan) }) { DocumentTags(document.id) }
            items(document.parts, key = { it.id }) { part ->
                PageCell(part, document.partName(part)) { actions.onPage(part.id) }
            }
        }
    }
}

@Composable
private fun PageCell(
    part: Part,
    name: String,
    onOpen: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(
                    onClickLabel = stringResource(R.string.document_open_page),
                    role = Role.Button,
                    onClick = onOpen,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Thumbnail(
            file = part.images.firstOrNull()?.thumbnail,
            modifier = Modifier.fillMaxWidth().aspectRatio(PAGE_RATIO),
        )
        Text(name, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
