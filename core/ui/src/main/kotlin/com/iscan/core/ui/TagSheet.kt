package com.iscan.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iscan.core.model.CategoryRules
import com.iscan.core.model.Tag
import com.iscan.core.model.TagError
import com.iscan.core.model.TagNode
import com.iscan.core.model.pathOf
import com.iscan.core.model.tree

private val INDENT = 24.dp

/** Deeper tags stay at the same place: their names would no longer fit. */
private const val MAX_INDENTS = 4

/** Space that shows how deep a tag is. */
val TagNode.indent: Dp
    get() = INDENT * depth.coerceAtMost(MAX_INDENTS)

/** Tags of one or several documents, to choose or to create. */
@Composable
fun TagPicker(
    documentIds: Set<Long>,
    onDismiss: () -> Unit,
    viewModel: TagViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = state ?: return
    TagSheet(
        title = stringResource(R.string.ui_tags),
        help = stringResource(R.string.ui_tags_help),
        choice =
            TagChoice(
                tags = current.tags,
                stateOf = { current.stateOf(documentIds, it) },
                onToggle = { viewModel.toggle(documentIds, it) },
            ),
        onDismiss = onDismiss,
        onCreate = { name, parentId -> viewModel.create(name, parentId, documentIds) },
    )
    TagErrorDialog(viewModel)
}

/** Says why a change was refused. */
@Composable
fun TagErrorDialog(viewModel: TagViewModel) {
    val error by viewModel.error.collectAsStateWithLifecycle()
    error?.let { RefusalDialog(tagErrorMessage(it), viewModel::dismissError) }
}

@Composable
private fun tagErrorMessage(error: TagError): String =
    stringResource(
        when (error) {
            TagError.NotFound -> R.string.ui_tag_missing
            TagError.NameBlank -> R.string.ui_tag_name_blank
            TagError.NameTaken -> R.string.ui_tag_name_taken
            TagError.ParentInvalid -> R.string.ui_tag_parent_invalid
            is TagError.Storage -> storageErrorText(error.cause)
        },
    )

/** Tags to tick. */
class TagChoice(
    val tags: List<Tag>,
    val stateOf: (tagId: Long) -> ToggleableState,
    val onToggle: (tagId: Long) -> Unit,
)

/** What is typed to find or create a tag. */
private class TagInput(
    text: MutableState<String>,
    parentId: MutableState<Long?>,
) {
    var text by text

    /** Tag that will hold the new one. */
    var parentId by parentId
    val focus = FocusRequester()
    val name: String
        get() = text.trim()

    fun clear() {
        text = ""
        parentId = null
    }
}

/** Tree of tags to tick. With [onCreate], what is typed to find a tag can also become a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagSheet(
    title: String,
    help: String,
    choice: TagChoice,
    onDismiss: () -> Unit,
    onCreate: ((name: String, parentId: Long?) -> Unit)? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { SheetHandle() },
    ) {
        // The list gives its place to the rest, so that « Terminé » is always on screen.
        Column {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                HelpText(help)
            }
            TagTree(choice, onCreate, Modifier.weight(1f, fill = false))
            PrimaryAction(
                text = stringResource(R.string.ui_done),
                onClick = onDismiss,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun TagTree(
    choice: TagChoice,
    onCreate: ((name: String, parentId: Long?) -> Unit)?,
    modifier: Modifier,
) {
    val typed = rememberSaveable { mutableStateOf("") }
    val parentId = rememberSaveable { mutableStateOf<Long?>(null) }
    val input = remember { TagInput(typed, parentId) }
    val name = input.name
    val parent = choice.tags.firstOrNull { it.id == input.parentId }
    val create =
        onCreate?.takeIf { name.isNotEmpty() && choice.tags.none { it.isNamed(name) } }?.let { save ->
            {
                save(name, parent?.id)
                input.clear()
            }
        }
    TagField(input, parent, onCreate != null, create)
    LazyColumn(modifier.fillMaxWidth()) {
        if (create != null) item(key = "create") { CreateRow(name, parent, create) }
        items(choice.tags.found(name), key = { it.tag.id }) { node ->
            val id = node.tag.id
            val addChild = {
                input.clear()
                input.parentId = id
                input.focus.requestFocus()
                Unit
            }
            TagRow(
                node = node,
                name = if (name.isEmpty()) node.tag.name else choice.tags.pathOf(node.tag),
                state = choice.stateOf(id),
                onToggle = { choice.onToggle(id) },
                onAddChild = addChild.takeIf { onCreate != null },
            )
        }
    }
}

private fun Tag.isNamed(text: String) = CategoryRules.comparableName(name) == CategoryRules.comparableName(text)

/** The whole tree, or the tags whose name contains [text], without the ones above them. */
private fun List<Tag>.found(text: String): List<TagNode> {
    if (text.isEmpty()) return tree()
    val wanted = CategoryRules.comparableName(text)
    return tree().filter { wanted in CategoryRules.comparableName(it.tag.name) }.map { it.copy(depth = 0) }
}

@Composable
private fun TagField(
    input: TagInput,
    parent: Tag?,
    canCreate: Boolean,
    onCreate: (() -> Unit)?,
) {
    val label =
        when {
            parent != null -> stringResource(R.string.ui_tag_new_in, parent.name)
            canCreate -> stringResource(R.string.ui_tag_find_or_create)
            else -> stringResource(R.string.ui_tag_find)
        }
    OutlinedTextField(
        value = input.text,
        onValueChange = { input.text = it },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).focusRequester(input.focus),
        label = { Text(label) },
        trailingIcon = {
            if (input.text.isNotEmpty() || parent != null) {
                ActionIcon(
                    icon = R.drawable.ui_close,
                    description = stringResource(R.string.ui_clear),
                    onClick = input::clear,
                )
            }
        },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions =
            KeyboardActions {
                if (onCreate !=
                    null
                ) {
                    onCreate()
                } else {
                    defaultKeyboardAction(ImeAction.Done)
                }
            },
        singleLine = true,
    )
}

@Composable
private fun CreateRow(
    name: String,
    parent: Tag?,
    onCreate: () -> Unit,
) {
    val text =
        if (parent == null) {
            stringResource(R.string.ui_tag_create, name)
        } else {
            stringResource(R.string.ui_tag_create_in, name, parent.name)
        }
    TextButton(onCreate, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp)) {
        Icon(painterResource(R.drawable.ui_add), contentDescription = null)
        Text(text, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun TagRow(
    node: TagNode,
    name: String,
    state: ToggleableState,
    onToggle: () -> Unit,
    onAddChild: (() -> Unit)?,
) {
    Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .triStateToggleable(state, role = Role.Checkbox, onClick = onToggle)
                    .heightIn(min = 52.dp)
                    .padding(start = 24.dp + node.indent, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TriStateCheckbox(state, onClick = null)
            Text(name, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
        }
        if (onAddChild != null) {
            ActionIcon(R.drawable.ui_add, stringResource(R.string.ui_tag_add_child, node.tag.name), onAddChild)
        }
    }
}
