package com.iscan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.text.NumberFormat
import java.util.Locale

private const val KILO = 1_000.0
private const val MEGA = 1_000_000.0
private const val GIGA = 1_000_000_000.0

// The interface is in French only, whatever the language of the phone.
@Composable
fun formatSize(bytes: Long): String {
    val number = NumberFormat.getNumberInstance(Locale.FRENCH)
    val (unit, value) =
        when {
            bytes >= GIGA -> R.string.ui_size_gb to bytes / GIGA
            bytes >= MEGA -> R.string.ui_size_mb to bytes / MEGA
            else -> R.string.ui_size_kb to (bytes / KILO).coerceAtLeast(1.0)
        }
    number.maximumFractionDigits = if (unit == R.string.ui_size_kb) 0 else 1
    return stringResource(unit, number.format(value))
}
