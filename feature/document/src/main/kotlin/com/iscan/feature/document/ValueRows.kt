package com.iscan.feature.document

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.FieldValue
import com.iscan.core.model.FieldValues
import com.iscan.core.model.RemovedValue
import com.iscan.core.model.ValueOrigin
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

private const val QR_CODE = "QR_CODE"

/** A field and its values. [onAdd] is null when no value can be added. */
@Composable
internal fun FieldSection(
    field: FieldValues,
    isCorrecting: Boolean,
    actions: ContentActions,
    onAdd: (() -> Unit)?,
) {
    val title = field.title()
    Column(Modifier.padding(start = PANEL_PADDING, end = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FieldName(title, Modifier.weight(1f))
            if (onAdd != null) {
                ActionIcon(UiR.drawable.ui_add, stringResource(R.string.document_add_value, title), onAdd)
            }
        }
        field.values.forEach { value ->
            val edit = { actions.edit(EditTarget.Value(value.id, field.field)) }
            ValueRow(
                value = value,
                actions = actions,
                modifier =
                    if (isCorrecting) {
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.document_correct),
                            role = Role.Button,
                            onClick = edit,
                        )
                    } else {
                        Modifier
                    },
            ) {
                if (isCorrecting) {
                    ValueMenu(value, field.field, actions)
                } else {
                    ValueActions(value.value, linkOf(field.field, value.value))
                }
            }
        }
    }
}

@Composable
private fun FieldName(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ValueRow(
    value: FieldValue,
    actions: ContentActions,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(value.value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge)
                if (value.origin == ValueOrigin.MANUAL) ManualMark()
            }
            trailing()
        }
        ValueWarnings(value) { actions.correct(Correction.Confirm(value.id)) }
    }
}

/** Discreet: a small pencil, named for TalkBack. */
@Composable
internal fun ManualMark(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(UiR.drawable.ui_edit),
        contentDescription = stringResource(R.string.document_manual),
        modifier = modifier.padding(start = 8.dp).size(16.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ValueWarnings(
    value: FieldValue,
    onConfirm: () -> Unit,
) {
    if (value.isDoubtful) Warning(stringResource(R.string.document_doubtful))
    if (value.needsReview) ReviewNotice(stringResource(R.string.document_needs_review), onConfirm)
}

@Composable
internal fun ReviewNotice(
    text: String,
    onConfirm: () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Warning(text)
        TextButton(onConfirm, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.document_confirm)) }
    }
}

/** Copy, and what another application can do with the value. */
@Composable
private fun ValueActions(
    text: String,
    link: ValueLink?,
) {
    val context = LocalContext.current
    val copy = rememberCopy()
    if (link != null) {
        val open = {
            if (!context.open(link)) {
                // The value itself is still useful.
                copy(text)
                Toast.makeText(context, R.string.document_no_application, Toast.LENGTH_LONG).show()
            }
        }
        ActionIcon(link.kind.icon, stringResource(link.kind.label, text), open)
    }
    ActionIcon(UiR.drawable.ui_content_copy, stringResource(R.string.document_copy, text), { copy(text) })
}

/** A QR code or barcode, with its raw content. */
@Composable
internal fun CodeRow(code: DetectedCode) {
    val name = if (code.format == QR_CODE) stringResource(R.string.document_qr_code) else code.format
    Column(Modifier.padding(start = PANEL_PADDING, end = 4.dp)) {
        FieldName(name)
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(code.content, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            ValueActions(code.content, webAddress(code.content)?.let { ValueLink(ValueLink.Kind.OPEN, it) })
        }
    }
}

@Composable
internal fun RemovedRow(
    removed: RemovedValue,
    fieldName: String,
    onRestore: () -> Unit,
) {
    Row(
        modifier = Modifier.padding(start = PANEL_PADDING, end = 4.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.document_removed_value, fieldName, removed.value),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onRestore, Modifier.heightIn(min = 48.dp)) { Text(stringResource(UiR.string.ui_restore)) }
    }
}
