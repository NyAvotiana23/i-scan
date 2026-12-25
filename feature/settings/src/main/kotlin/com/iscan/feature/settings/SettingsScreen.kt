package com.iscan.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.ReadingSettings
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.LoadingState
import com.iscan.core.ui.SectionTitle
import com.iscan.core.ui.Stepper
import com.iscan.core.ui.R as UiR

private const val LABEL_STEP = 5

/** Everything here has a good default: the application never needs this screen. */
@Composable
internal fun SettingsScreen(
    onBack: () -> Unit,
    onFields: () -> Unit,
    onBackup: () -> Unit,
    links: SettingsLinks,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val reading by viewModel.reading.collectAsStateWithLifecycle()
    val failure by viewModel.failure.collectAsStateWithLifecycle()
    StorageDialog(failure, viewModel::dismissFailure)
    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_title), onBack) }) { padding ->
        val settings = reading
        if (settings == null) {
            LoadingState(Modifier.padding(padding))
        } else {
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                LinkRow(
                    title = stringResource(R.string.settings_categories),
                    help = stringResource(R.string.settings_categories_help),
                    onClick = links.onCategories,
                )
                LinkRow(
                    title = stringResource(R.string.settings_fields),
                    help = stringResource(R.string.settings_fields_help),
                    onClick = onFields,
                )
                HorizontalDivider()
                PhoneRegion(settings.phoneRegion, viewModel::setPhoneRegion)
                HorizontalDivider()
                LabelLength(settings.labelLength, viewModel::setLabelLength)
                HorizontalDivider()
                ExportRows(links)
                HorizontalDivider()
                LinkRow(
                    title = stringResource(R.string.settings_backup),
                    help = stringResource(R.string.settings_backup_help),
                    onClick = onBackup,
                )
                HorizontalDivider()
                VersionRow()
            }
        }
    }
}

@Composable
private fun ExportRows(links: SettingsLinks) {
    LinkRow(
        title = stringResource(R.string.settings_prompts),
        help = stringResource(R.string.settings_prompts_help),
        onClick = links.onPrompts,
    )
    LinkRow(
        title = stringResource(R.string.settings_presets),
        help = stringResource(R.string.settings_presets_help),
        onClick = links.onPresets,
    )
    LinkRow(
        title = stringResource(R.string.settings_columns),
        help = stringResource(R.string.settings_columns_help),
        onClick = links.onColumns,
    )
}

@Composable
private fun PhoneRegion(
    region: String,
    onChange: (String) -> Unit,
) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    // The numbers already read keep the former region until they are read again.
    var hasChanged by rememberSaveable { mutableStateOf(false) }
    val change = { chosen: String ->
        hasChanged = hasChanged || chosen != region
        onChange(chosen)
    }
    LinkRow(
        title = stringResource(R.string.settings_region),
        help = stringResource(R.string.settings_region_help),
        value = regionName(region),
        onClick = { isChoosing = true },
    )
    if (region != ReadingSettings.DEFAULT_PHONE_REGION) {
        RestoreButton(regionName(ReadingSettings.DEFAULT_PHONE_REGION)) {
            change(ReadingSettings.DEFAULT_PHONE_REGION)
        }
    }
    if (hasChanged) Column(Modifier.padding(16.dp)) { ReapplySection() }
    if (isChoosing) {
        RegionDialog(
            selected = region,
            onSelect = {
                isChoosing = false
                change(it)
            },
            onDismiss = { isChoosing = false },
        )
    }
}

@Composable
private fun LabelLength(
    length: Int,
    onChange: (Int) -> Unit,
) {
    Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
        Stepper(
            title = stringResource(R.string.settings_label_length),
            help = stringResource(R.string.settings_label_length_help),
            value = length,
            range = ReadingSettings.LABEL_LENGTHS,
            step = LABEL_STEP,
            onChange = onChange,
        )
    }
    if (length != ReadingSettings.DEFAULT_LABEL_LENGTH) {
        RestoreButton(ReadingSettings.DEFAULT_LABEL_LENGTH.toString()) {
            onChange(ReadingSettings.DEFAULT_LABEL_LENGTH)
        }
    }
}

/** Says which value comes back. */
@Composable
private fun RestoreButton(
    defaultValue: String,
    onRestore: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        TextButton(onRestore, Modifier.padding(end = 8.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.settings_restore_value, defaultValue))
        }
    }
}

@Composable
private fun VersionRow() {
    val context = LocalContext.current
    val version =
        remember {
            context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionName
                .orEmpty()
        }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.settings_version))
        HelpText(version)
    }
}
