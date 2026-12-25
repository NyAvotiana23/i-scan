package com.iscan.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.StorageUsage
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.formatSize

/** Space used, privacy, licenses and version: the end of the settings. */
@Composable
internal fun AboutRows(
    onLicenses: () -> Unit,
    viewModel: StorageUsageViewModel = hiltViewModel(),
) {
    val usage by viewModel.usage.collectAsStateWithLifecycle()
    StorageRow(usage)
    // The terms of ML Kit ask the applications to say so.
    InfoRow(stringResource(R.string.settings_privacy)) { HelpText(stringResource(R.string.settings_privacy_help)) }
    LinkRow(
        title = stringResource(R.string.settings_licenses),
        help = stringResource(R.string.settings_licenses_help),
        onClick = onLicenses,
    )
    InfoRow(stringResource(R.string.settings_version)) { HelpText(versionName()) }
}

@Composable
private fun StorageRow(usage: StorageUsage?) {
    InfoRow(stringResource(R.string.settings_storage)) {
        // The lines are there from the start: nothing below them moves.
        val size = @Composable { bytes: Long? -> if (bytes == null) "…" else formatSize(bytes) }
        HelpText(stringResource(R.string.settings_storage_images, size(usage?.images)))
        HelpText(stringResource(R.string.settings_storage_database, size(usage?.database)))
        HelpText(stringResource(R.string.settings_storage_temporary, size(usage?.temporary)))
        HelpText(stringResource(R.string.settings_storage_help))
    }
}

@Composable
private fun InfoRow(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(title)
        content()
    }
}

@Composable
private fun versionName(): String {
    val context = LocalContext.current
    return remember {
        context.packageManager
            .getPackageInfo(context.packageName, 0)
            .versionName
            .orEmpty()
    }
}
