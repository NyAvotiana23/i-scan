package com.iscan.feature.document

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.model.Document
import com.iscan.core.model.DocumentError
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.ReorderableList
import com.iscan.core.ui.Thumbnail

/** Each move is saved at once. */
@Composable
internal fun ReorderScreen(
    document: Document,
    refusal: DocumentError?,
    onReorder: (List<Long>) -> Unit,
    onDone: () -> Unit,
) {
    val title = if (document.isBook) R.string.document_reorder_pages else R.string.document_reorder_faces
    Scaffold(
        topBar = { BackTopBar(stringResource(title), onDone, subtitle = document.code) },
        bottomBar = { BottomActions { PrimaryAction(stringResource(R.string.document_reorder_done), onDone) } },
    ) { padding ->
        ReorderableList(
            items = document.parts,
            key = { it.id },
            name = { document.partName(it) },
            onReorder = onReorder,
            modifier = Modifier.padding(padding),
            resetKey = refusal,
        ) { part, rowModifier, handle ->
            Row(
                modifier =
                    rowModifier
                        .semantics(mergeDescendants = true) {}
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .heightIn(min = 80.dp)
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumbnail(part.images.firstOrNull()?.thumbnail, Modifier.size(64.dp))
                Text(document.partName(part), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                handle()
            }
        }
    }
}
