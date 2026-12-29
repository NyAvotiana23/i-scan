package com.iscan.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iscan.core.model.DocumentSummary
import com.iscan.core.model.OcrStatus
import com.iscan.core.ui.Thumbnail
import com.iscan.core.ui.documentLabel
import com.iscan.core.ui.formatDate
import com.iscan.core.ui.R as UiR

private val THUMBNAIL_SIZE = 64.dp

/** A long press starts the selection; then a tap adds or removes a document. */
@Composable
internal fun DocumentRow(
    document: DocumentSummary,
    tags: List<String>,
    isSelected: Boolean,
    /** Null while selecting: a tap then selects. */
    onOpen: ((Long) -> Unit)?,
    onToggle: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val toggleLabel = stringResource(if (isSelected) R.string.library_unselect else R.string.library_select)
    val background = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(background)
                .combinedClickable(
                    onClickLabel = if (onOpen == null) toggleLabel else stringResource(R.string.library_open),
                    role = Role.Button,
                    onLongClickLabel = toggleLabel,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggle(document.id)
                    },
                    onClick = { (onOpen ?: onToggle)(document.id) },
                ).semantics { if (onOpen == null) selected = isSelected }
                .heightIn(min = 80.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Thumbnail(document.thumbnail, Modifier.size(THUMBNAIL_SIZE))
            if (isSelected) SelectedMark(Modifier.align(Alignment.BottomEnd))
        }
        DocumentTexts(document, tags, Modifier.weight(1f))
    }
}

@Composable
private fun DocumentTexts(
    document: DocumentSummary,
    tags: List<String>,
    modifier: Modifier = Modifier,
) {
    val date = remember(document.addedAt) { formatDate(document.addedAt) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = documentLabel(document.label, document.ocrStatus),
            style = MaterialTheme.typography.titleMedium,
            // A missing label is a state, not a name.
            color =
                with(MaterialTheme.colorScheme) { if (document.label == null) onSurfaceVariant else onSurface },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${document.code} · $date",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (tags.isNotEmpty()) TagNames(tags)
        // Without a label, the title already gives the state.
        if (document.label != null && document.ocrStatus != OcrStatus.DONE) {
            Text(
                text = documentLabel(null, document.ocrStatus),
                style = MaterialTheme.typography.bodySmall,
                color =
                    with(MaterialTheme.colorScheme) {
                        if (document.ocrStatus == OcrStatus.ERROR) error else onSurfaceVariant
                    },
            )
        }
    }
}

/** Pills rather than one line of text: the labels must be seen at a glance. */
@Composable
private fun TagNames(names: List<String>) {
    val description = "${stringResource(UiR.string.ui_tags)} : ${names.joinToString()}"
    FlowRow(
        modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        maxLines = 2,
    ) {
        names.forEach { name ->
            Text(
                text = name,
                modifier =
                    Modifier
                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SelectedMark(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(UiR.drawable.ui_check),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(4.dp).size(16.dp),
    )
}
