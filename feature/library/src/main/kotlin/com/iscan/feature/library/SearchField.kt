package com.iscan.feature.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.SearchScope
import com.iscan.core.ui.ActionIcon
import com.iscan.core.ui.R as UiR

/** Searches while typing, in the filters chosen below. Where to search is proposed once the user is there. */
@Composable
internal fun SearchField(search: LibraryQuery) {
    val query by search.text.collectAsStateWithLifecycle()
    val scope by search.scope.collectAsStateWithLifecycle()
    var isFocused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = search::search,
        modifier =
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp).onFocusChanged {
                isFocused =
                    it.isFocused
            },
        // A placeholder would leave the field without a name for TalkBack once it is filled.
        label = { Text(stringResource(R.string.library_search)) },
        leadingIcon = { Icon(painterResource(UiR.drawable.ui_search), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                ActionIcon(
                    icon = UiR.drawable.ui_close,
                    description = stringResource(R.string.library_search_clear),
                    onClick = { search.search("") },
                )
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The results are already there: only the keyboard is in the way.
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        singleLine = true,
    )
    if (isFocused || query.isNotEmpty() || scope != SearchScope.EVERYTHING) ScopeFilters(scope, search::searchIn)
}
