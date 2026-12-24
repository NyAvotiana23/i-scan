package com.iscan.feature.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

private const val DISABLED_ALPHA = 0.38f

@Composable
internal fun SectionTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun HelpText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One option of a group, with the reason to choose it. */
@Composable
internal fun RadioRow(
    title: String,
    help: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(isSelected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = isSelected, onClick = null, enabled = enabled)
        Column {
            val color = LocalContentColor.current
            Text(title, color = if (enabled) color else color.copy(alpha = DISABLED_ALPHA))
            HelpText(help)
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    help: String,
    isChecked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(isChecked, role = Role.Switch, onValueChange = onChange)
                .heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            HelpText(help)
        }
        Switch(checked = isChecked, onCheckedChange = null)
    }
}

/** Number changed with two buttons, always within [range]. */
@Composable
internal fun Stepper(
    title: String,
    help: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    step: Int = 1,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            HelpText(help)
        }
        ActionIcon(
            icon = UiR.drawable.ui_remove,
            description = stringResource(R.string.category_decrease, title),
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first,
        )
        Text(
            text = value.toString(),
            modifier = Modifier.widthIn(min = 32.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        ActionIcon(
            icon = UiR.drawable.ui_add,
            description = stringResource(R.string.category_increase, title),
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last,
        )
    }
}
