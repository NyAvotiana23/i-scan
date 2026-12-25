package com.iscan.feature.settings

import android.content.res.Resources
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.iscan.core.ui.BackTopBar
import com.iscan.core.ui.LoadingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.iscan.core.ui.R as UiR

@Composable
internal fun LicensesScreen(
    files: LicenseFiles,
    onBack: () -> Unit,
) {
    val resources = LocalResources.current
    val licenses by produceState<List<License>?>(null) { value = resources.readLicenses(files) }
    var opened by rememberSaveable { mutableStateOf<Int?>(null) }
    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings_licenses), onBack) }) { padding ->
        when (val current = licenses) {
            null -> {
                LoadingState(Modifier.padding(padding))
            }

            else -> {
                LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                    itemsIndexed(current) { index, license ->
                        LinkRow(
                            title = license.library,
                            help = license.text.lineSequence().first(),
                            onClick = { opened = index },
                        )
                    }
                }
            }
        }
    }
    opened?.let { licenses?.getOrNull(it) }?.let { LicenseDialog(it, onDismiss = { opened = null }) }
}

@Composable
private fun LicenseDialog(
    license: License,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(license.library) },
        text = {
            // Selectable: some licenses are only an address. Line by line: some have a hundred thousand characters.
            SelectionContainer { LazyColumn { items(license.text.lines()) { Text(it) } } }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_close)) } },
    )
}

/** The BSD license asks for its text, and the plugin only finds its address for these two. */
private val FULL_TEXTS =
    mapOf(
        "RE2/J" to R.raw.settings_license_re2j,
        "Preferences External Protobuf" to R.raw.settings_license_protobuf,
    )

private suspend fun Resources.readLicenses(files: LicenseFiles): List<License> =
    withContext(Dispatchers.IO) {
        parseLicenses(
            index = readRaw(files.index).decodeToString(),
            texts = readRaw(files.texts),
            fullTexts = FULL_TEXTS.mapValues { readRaw(it.value).decodeToString().trim() },
        )
    }

private fun Resources.readRaw(
    @RawRes id: Int,
): ByteArray = openRawResource(id).use { it.readBytes() }
