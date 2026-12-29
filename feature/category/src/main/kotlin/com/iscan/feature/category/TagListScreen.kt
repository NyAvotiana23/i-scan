package com.iscan.feature.category

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.TagNode
import com.iscan.core.model.tree
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.BottomActions
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.MessageState
import com.iscan.core.ui.PrimaryAction
import com.iscan.core.ui.TagErrorDialog
import com.iscan.core.ui.TagState
import com.iscan.core.ui.TagViewModel
import com.iscan.core.ui.indent
import com.iscan.core.ui.R as UiR

/** Identifier that no saved tag has. */
private const val NEW_TAG = 0L

/** « Libellés », to rename, move and delete them. They are mostly created while sorting a document. */
@Composable
internal fun TagListScreen(
    onBack: () -> Unit,
    viewModel: TagViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editedId by rememberSaveable { mutableStateOf<Long?>(null) }
    Scaffold(
        topBar = { BackTopBar(stringResource(UiR.string.ui_tags), onBack) },
        bottomBar = {
            BottomActions {
                PrimaryAction(stringResource(R.string.tag_new), { editedId = NEW_TAG }, icon = UiR.drawable.ui_add)
            }
        },
    ) { padding ->
        val current = state
        when {
            current == null -> {
                LoadingState(Modifier.padding(padding))
            }

            current.tags.isEmpty() -> {
                MessageState(
                    icon = UiR.drawable.ui_label,
                    title = stringResource(R.string.tag_empty_title),
                    message = stringResource(R.string.tag_empty_message),
                    modifier = Modifier.padding(padding),
                    photo = R.drawable.tag_photo_empty,
                )
            }

            else -> {
                TagTree(current, onTag = { editedId = it }, Modifier.padding(padding))
            }
        }
        val edited = current?.tags?.firstOrNull { it.id == editedId }
        if (current != null && (edited != null || editedId == NEW_TAG)) {
            TagDialog(edited, current.tags, viewModel, onDismiss = { editedId = null })
        }
    }
    TagErrorDialog(viewModel)
}

@Composable
private fun TagTree(
    state: TagState,
    onTag: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier) {
        items(state.tags.tree(), key = { it.tag.id }) { node ->
            TagRow(node, state.countOf(node.tag.id), { onTag(node.tag.id) }, Modifier.animateItem())
        }
    }
}

@Composable
private fun TagRow(
    node: TagNode,
    documentCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(R.string.category_edit),
                    role = Role.Button,
                    onClick = onClick,
                ).heightIn(min = 64.dp)
                .padding(start = 16.dp + node.indent, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ui_label),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(Modifier.weight(1f)) {
            Text(node.tag.name, style = MaterialTheme.typography.titleMedium)
            Text(
                text = pluralStringResource(R.plurals.category_documents, documentCount, documentCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
