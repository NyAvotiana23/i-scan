package com.iscan.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.ReadingSettings
import com.iscan.core.ui.FormTextField
import com.iscan.core.ui.RadioRow
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import com.iscan.core.ui.R as UiR

// The interface is in French only, whatever the language of the phone.
internal fun regionName(code: String): String =
    Locale
        .Builder()
        .setRegion(code)
        .build()
        .getDisplayCountry(Locale.FRENCH)

/** Countries whose name contains [query], by name; the default one comes first. Case and accents are ignored. */
internal fun regions(query: String): List<String> {
    val collator = Collator.getInstance(Locale.FRENCH)
    val words = query.trim().withoutAccents()
    return Locale
        .getISOCountries()
        .filter { words in regionName(it).withoutAccents() }
        .sortedWith(
            compareBy<String> { it != ReadingSettings.DEFAULT_PHONE_REGION }.thenBy(collator) { regionName(it) },
        )
}

private val accents = Regex("\\p{Mn}+")

private fun String.withoutAccents(): String =
    Normalizer
        .normalize(this, Normalizer.Form.NFD)
        .replace(accents, "")
        .lowercase(Locale.FRENCH)

@Composable
internal fun RegionDialog(
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(query) { regions(query) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_region)) },
        text = {
            Column {
                FormTextField(query, stringResource(R.string.settings_region_search), onChange = { query = it })
                LazyColumn(Modifier.weight(1f, fill = false).selectableGroup()) {
                    items(shown, key = { it }) { code ->
                        RadioRow(
                            title = regionName(code),
                            help = code,
                            isSelected = code == selected,
                            onSelect = { onSelect(code) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    )
}
