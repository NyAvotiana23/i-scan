package com.iscan.feature.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

/** Searches while typing, in the category chosen below. */
@Composable
internal fun SearchField(
    query: String,
    onChange: (String) -> Unit,
) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        placeholder = { Text(stringResource(R.string.library_search)) },
        leadingIcon = { Icon(painterResource(UiR.drawable.ui_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                ActionIcon(UiR.drawable.ui_close, stringResource(R.string.library_search_clear), { onChange("") })
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results are already there: only the keyboard is in the way.
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        singleLine = true,
    )
}
