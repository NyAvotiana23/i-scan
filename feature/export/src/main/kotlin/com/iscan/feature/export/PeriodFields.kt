package com.iscan.feature.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import com.iscan.core.ui.R as UiR

// The interface is in French only, whatever the language of the phone.
private val DAY = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.FRENCH)

@Composable
internal fun PeriodFields(
    draft: ExportDraft,
    onEdit: ((ExportDraft) -> ExportDraft) -> Unit,
) {
    Column(
        modifier = Modifier.padding(start = 40.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DayRow(
            title = stringResource(R.string.export_from),
            date = draft.from,
            openText = stringResource(R.string.export_from_open),
            onSelect = { date -> onEdit { it.withFrom(date) } },
        )
        DayRow(
            title = stringResource(R.string.export_to),
            date = draft.to,
            openText = stringResource(R.string.export_to_open),
            onSelect = { date -> onEdit { it.withTo(date) } },
        )
    }
}

@Composable
private fun DayRow(
    title: String,
    date: LocalDate?,
    openText: String,
    onSelect: (LocalDate?) -> Unit,
) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    ActionRow(
        title = title,
        help = date?.format(DAY) ?: openText,
        clickLabel = stringResource(R.string.export_change),
        onClick = { isChoosing = true },
        trailing = {
            if (date != null) TextButton({ onSelect(null) }) { Text(stringResource(R.string.export_clear_date)) }
        },
    )
    if (isChoosing) DayDialog(date, onSelect, onDismiss = { isChoosing = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDialog(
    date: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    // The picker counts in UTC whatever the time zone of the phone.
    val initial = (date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(initialSelectedDateMillis = initial)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let {
                        onSelect(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    onDismiss()
                },
            ) { Text(stringResource(R.string.export_choose_date)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(UiR.string.ui_cancel)) } },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}
