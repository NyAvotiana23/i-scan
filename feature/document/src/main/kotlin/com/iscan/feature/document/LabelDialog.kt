package com.iscan.feature.document

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.CorrectedElement
import com.iscan.core.ui.HelpText
import com.iscan.core.ui.R as UiR

/** Shown over any view of the detail: an interrupted label can be taken up again from all of them. */
@Composable
internal fun LabelEditor(models: ContentModels) {
    val editor by models.editor.state.collectAsStateWithLifecycle()
    val state by models.content.state.collectAsStateWithLifecycle()
    val typing = editor?.takeIf { it.target == EditTarget.Label } ?: return
    LabelDialog(typing, state.content?.isLabelManual == true, models.editor, models.content::correct)
}

/** Label of a document in pages. In faces, it follows the company. */
@Composable
private fun LabelDialog(
    editor: EditorState,
    isManual: Boolean,
    viewModel: EditorViewModel,
    onCorrect: (Correction) -> Unit,
) {
    val giveUpFor = { correction: Correction ->
        viewModel.discard(EditTarget.Label)
        onCorrect(correction)
    }
    AlertDialog(
        // A tap outside keeps the draft, « Annuler » gives it up.
        onDismissRequest = viewModel::close,
        title = { Text(stringResource(R.string.document_label_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                EditorField(
                    text = editor.input.value,
                    label = stringResource(R.string.document_label),
                    onChange = { viewModel.type(EditInput(it)) },
                    onDone = viewModel::save,
                    isReadOnly = editor.isSaving,
                )
                HelpText(stringResource(R.string.document_label_help))
                if (isManual) {
                    TextButton({ giveUpFor(Correction.Undo(CorrectedElement.Label)) }) {
                        Text(stringResource(R.string.document_undo))
                    }
                    TextButton({ giveUpFor(Correction.RestoreLabel) }) {
                        Text(stringResource(R.string.document_restore_label))
                    }
                }
                EditorNotice(editor)
            }
        },
        confirmButton = {
            TextButton(
                viewModel::save,
                enabled = editor.isChanged && !editor.isSaving,
            ) { Text(stringResource(UiR.string.ui_save)) }
        },
        dismissButton = {
            TextButton({ viewModel.discard(EditTarget.Label) }) { Text(stringResource(UiR.string.ui_cancel)) }
        },
    )
}
