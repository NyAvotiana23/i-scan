package com.iscan.feature.document

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldType
import com.iscan.core.ui.isShortWindow
import com.iscan.core.ui.R as UiR

/**
 * Replaces the panel while typing: the image stays above, and the buttons just over the keyboard. In a short window,
 * they are beside the field, which would otherwise have no height left.
 */
@Composable
internal fun EditorPanel(
    editor: EditorState,
    sheet: FieldSheet?,
    viewModel: EditorViewModel,
    modifier: Modifier = Modifier,
) {
    val isShort = isShortWindow()
    val spacing = Arrangement.spacedBy(8.dp)
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = PANEL_PADDING, vertical = 8.dp),
        verticalArrangement = spacing,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EditorFields(editor, sheet, viewModel, Modifier.weight(1f))
            if (isShort) {
                Column(Modifier.width(IntrinsicSize.Max), verticalArrangement = spacing) {
                    EditorButtons(editor, viewModel, Modifier.fillMaxWidth())
                }
            }
        }
        // Out of what scrolls: it must be seen while typing.
        EditorNotice(editor)
        if (!isShort) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EditorButtons(editor, viewModel, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EditorButtons(
    editor: EditorState,
    viewModel: EditorViewModel,
    modifier: Modifier,
) {
    OutlinedButton({ viewModel.discard(editor.target) }, modifier.heightIn(min = 48.dp)) {
        Text(stringResource(UiR.string.ui_cancel))
    }
    Button(viewModel::save, modifier.heightIn(min = 48.dp), enabled = editor.isChanged && !editor.isSaving) {
        Text(stringResource(UiR.string.ui_save))
    }
}

@Composable
private fun EditorFields(
    editor: EditorState,
    sheet: FieldSheet?,
    viewModel: EditorViewModel,
    modifier: Modifier = Modifier,
) {
    val isText = editor.target is EditTarget.Text || editor.target is EditTarget.NewLines
    // A page of text scrolls inside its own field.
    Column(if (isText) modifier else modifier.verticalScroll(rememberScrollState())) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(editor.target) { focus.requestFocus() }
        val input = editor.input
        if (input.name != null) {
            EditorField(
                text = input.name,
                label = stringResource(R.string.document_free_name),
                onChange = { viewModel.type(editor.input.copy(name = it)) },
                modifier = if (editor.target is EditTarget.NewFreeField) Modifier.focusRequester(focus) else Modifier,
                options = keyboardFor(null, ImeAction.Next),
                isReadOnly = editor.isSaving,
            )
        }
        val field = editor.target.field
        EditorField(
            text = input.value,
            label = valueLabel(editor.target, sheet),
            onChange = { viewModel.type(editor.input.copy(value = it)) },
            modifier =
                Modifier
                    .then(if (isText) Modifier.weight(1f).fillMaxHeight() else Modifier)
                    .then(if (editor.target is EditTarget.NewFreeField) Modifier else Modifier.focusRequester(focus)),
            isSingleLine = !isText,
            options = if (isText) KeyboardOptions(KeyboardCapitalization.Sentences) else keyboardFor(field),
            onDone = viewModel::save,
            isReadOnly = editor.isSaving,
        )
    }
}

@Composable
private fun valueLabel(
    target: EditTarget,
    sheet: FieldSheet?,
): String =
    when (target) {
        is EditTarget.Text -> stringResource(R.string.document_text)
        is EditTarget.Line -> stringResource(R.string.document_line)
        is EditTarget.NewLines -> stringResource(R.string.document_new_lines)
        EditTarget.Label -> stringResource(R.string.document_label)
        is EditTarget.NewFreeField -> stringResource(R.string.document_free_value)
        else -> target.field?.let { fieldTitle(it, sheet) }.orEmpty()
    }

@Composable
internal fun EditorNotice(editor: EditorState) {
    val error = editor.error
    when {
        error != null -> ErrorNotice(correctionErrorMessage(error))
        editor.isDraftLost -> Warning(stringResource(R.string.document_draft_lost))
        editor.isDoubtful -> Warning(stringResource(R.string.document_doubtful_editing))
    }
}

/** Keeps its own cursor: only the text goes through the view model. */
@Composable
internal fun EditorField(
    text: String,
    label: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isSingleLine: Boolean = true,
    options: KeyboardOptions = KeyboardOptions.Default,
    onDone: () -> Unit = {},
    /** Rather than disabled, which would close the keyboard. */
    isReadOnly: Boolean = false,
) {
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            val isTyped = it.text != value.text
            value = it
            if (isTyped) onChange(it.text)
        },
        modifier = modifier.fillMaxWidth(),
        readOnly = isReadOnly,
        label = { Text(label) },
        keyboardOptions = options,
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        singleLine = isSingleLine,
    )
}

private fun keyboardFor(
    field: FieldRef?,
    action: ImeAction = ImeAction.Done,
): KeyboardOptions {
    val type =
        when ((field as? FieldRef.BuiltIn)?.type) {
            FieldType.EMAIL -> KeyboardType.Email
            FieldType.PHONE -> KeyboardType.Phone
            FieldType.WEBSITE, FieldType.SOCIAL -> KeyboardType.Uri
            FieldType.SIRET, FieldType.SIREN -> KeyboardType.Number
            else -> KeyboardType.Text
        }
    val capitalization =
        if (type == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None
    return KeyboardOptions(capitalization = capitalization, keyboardType = type, imeAction = action)
}
