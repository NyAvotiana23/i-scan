package com.iscan.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iscan.core.model.StorageError
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.RefusalDialog
import com.iscan.core.ui.storageErrorText

/** Says why a change could not be saved, if so. */
@Composable
internal fun StorageDialog(
    failure: StorageError?,
    onDismiss: () -> Unit,
) {
    if (failure != null) RefusalDialog(stringResource(storageErrorText(failure)), onDismiss)
}

/** Opens a screen or a choice. [value] is the current one, if any. */
@Composable
internal fun LinkRow(
    title: String,
    help: String,
    onClick: () -> Unit,
    value: String? = null,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (value != null) Text(value, color = MaterialTheme.colorScheme.primary)
        HelpText(help)
    }
}
