package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.CorrectionOutcome
import com.iscan.core.model.DraftRepository
import com.iscan.core.model.FieldRef
import com.iscan.core.model.ImageContent
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

internal data class EditorState(
    val target: EditTarget,
    /** Saved text, before any typing. */
    val initial: EditInput,
    val input: EditInput,
    /** The format looks wrong. Saving stays possible. */
    val isDoubtful: Boolean = false,
    val error: CorrectionError? = null,
    /** What is typed is only on the screen: it would be lost if the application closed. */
    val isDraftLost: Boolean = false,
    /** What would be typed meanwhile would not be saved. */
    val isSaving: Boolean = false,
) {
    val isChanged: Boolean
        get() = input != initial
}

/** Text being typed. Every keystroke is kept as a draft until it is saved or given up. */
@HiltViewModel
internal class EditorViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val contents: ContentRepository,
        private val values: ValueRepository,
        private val draftStore: DraftRepository,
    ) : ViewModel() {
        private val documentId: Long = checkNotNull(savedState[DOCUMENT_ID])
        private val mutableState = MutableStateFlow<EditorState?>(null)
        private val drafts = MutableStateFlow<Map<String, String>>(emptyMap())
        private val savedChannel = Channel<ContentMessage>(Channel.BUFFERED)
        private var writing: Job? = null
        private var checking: Job? = null
        private var saving: Job? = null

        /** Null when nothing is being typed. */
        val state: StateFlow<EditorState?> = mutableState.asStateFlow()
        val messages: Flow<ContentMessage> = savedChannel.receiveAsFlow()

        /** An element whose typing was interrupted, or null. */
        val unfinished: StateFlow<EditTarget?> =
            combine(drafts, contents.observe(documentId), mutableState) { kept, content, editor ->
                content?.targetOfDraft(kept.keys).takeIf { editor == null }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), null)

        private val loading = viewModelScope.launch { drafts.value = draftStore.load(documentId) }

        /** Starts typing, from the draft if there is one. [proposed] was just chosen: it replaces an older value. */
        fun open(
            target: EditTarget,
            proposed: String = "",
        ) {
            viewModelScope.launch {
                loading.join()
                val initial = contents.observe(documentId).first()?.inputOf(target)
                if (initial == null) {
                    savedChannel.send(ContentMessage.Refused(CorrectionError.NotFound))
                    return@launch
                }
                val draft = drafts.value[target.draftKey]?.let { EditInput.fromDraft(it, target.hasName) }
                mutableState.value = EditorState(target, initial, initial)
                val input = draft ?: initial
                type(input.copy(value = proposed.ifEmpty { input.value }))
            }
        }

        fun type(input: EditInput) {
            val editor = state.value?.takeUnless { it.isSaving } ?: return
            mutableState.value = editor.copy(input = input, error = null)
            keepDraft(editor.target, input.takeIf { it != editor.initial })
            val field = editor.target.field ?: return
            checking?.cancel()
            checking =
                viewModelScope.launch {
                    val isDoubtful = values.isDoubtful(field, input.value)
                    updateEditor(editor.target) { it.copy(isDoubtful = isDoubtful) }
                }
        }

        /** Leaves without saving. What was typed can be taken up again. */
        fun close() {
            checking?.cancel()
            mutableState.value = null
        }

        /** Gives up what was typed. */
        fun discard(target: EditTarget) {
            keepDraft(target, null)
            close()
        }

        fun save() {
            val editor = state.value?.takeIf { saving?.isActive != true } ?: return
            if (!editor.isChanged) {
                close()
                return
            }
            mutableState.value = editor.copy(isSaving = true)
            saving =
                viewModelScope.launch {
                    val outcome = store(editor)
                    if (outcome is Outcome.Failure) {
                        updateEditor(editor.target) { it.copy(error = outcome.error, isSaving = false) }
                    } else {
                        keepDraft(editor.target, null)
                        // Another element may have been opened meanwhile.
                        if (state.value?.target == editor.target) close()
                        savedChannel.send(outcome.toMessage())
                    }
                }
        }

        private fun updateEditor(
            target: EditTarget,
            change: (EditorState) -> EditorState,
        ) = mutableState.update { if (it?.target == target) change(it) else it }

        private suspend fun store(editor: EditorState): CorrectionOutcome {
            val value = editor.input.value
            return when (val target = editor.target) {
                is EditTarget.Text -> {
                    storeText(target) { value }
                }

                is EditTarget.Line -> {
                    storeText(target.text) { it.withLine(target.index, value) }
                }

                is EditTarget.NewLines -> {
                    storeText(target.text) { it.withAddedLines(value) }
                }

                EditTarget.Label -> {
                    contents.setLabel(documentId, value.ifBlank { null })
                }

                is EditTarget.NewValue -> {
                    values.addValue(documentId, target.partId, target.field, value)
                }

                is EditTarget.NewFreeField -> {
                    values.addValue(documentId, target.partId, FieldRef.Free(editor.input.name.orEmpty()), value)
                }

                is EditTarget.Value -> {
                    storeValue(target.id, editor)
                }
            }
        }

        /** The text is made from the one saved now: another line may have been corrected meanwhile. */
        private suspend fun storeText(
            target: EditTarget.Text,
            change: (ImageContent) -> String?,
        ): CorrectionOutcome {
            val image = contents.observe(documentId).first()?.imageOf(target)
            val text = image?.let(change) ?: return Outcome.Failure(CorrectionError.NotFound)
            return contents.correctText(image.imageId, text)
        }

        private suspend fun storeValue(
            id: ValueId,
            editor: EditorState,
        ): CorrectionOutcome {
            if (editor.input.value.isBlank()) return Outcome.Failure(CorrectionError.EmptyValue)
            val (value, name) = editor.input
            return if (id is ValueId.Corrected && name != null && name != editor.initial.name) {
                values.renameFreeField(documentId, id, name, value)
            } else {
                values.changeValue(documentId, id, value)
            }
        }

        /** Writes follow each other: an older draft can never replace a newer one, or come back after a save. */
        private fun keepDraft(
            target: EditTarget,
            input: EditInput?,
        ) {
            val key = target.draftKey
            val draft = input?.toDraft()
            drafts.update { if (draft == null) it - key else it + (key to draft) }
            val previous = writing
            writing =
                viewModelScope.launch {
                    previous?.join()
                    val isLost = draftStore.save(documentId, key, draft) is Outcome.Failure
                    updateEditor(target) { it.copy(isDraftLost = isLost) }
                }
        }
    }

/** Text with another line at [index], or null when there is no such line. */
private fun ImageContent.withLine(
    index: Int,
    line: String,
): String? {
    val lines = lineTexts?.toMutableList()?.takeIf { index in it.indices } ?: return null
    // A line break would shift every line below it.
    lines[index] = line.replace('\n', ' ')
    return lines.joinToString("\n")
}

/** Blank lines typed by mistake are not added. */
private fun ImageContent.withAddedLines(added: String): String? {
    val lines = added.lines().filter { it.isNotBlank() }.ifEmpty { return null }
    // An image without text has one empty line: it is not kept above the new ones.
    val current = if (text.isBlank()) emptyList() else text.split('\n')
    return (current + lines).joinToString("\n")
}

/** Field whose format can be checked. */
internal val EditTarget.field: FieldRef?
    get() =
        when (this) {
            is EditTarget.NewValue -> field
            is EditTarget.Value -> field
            else -> null
        }
