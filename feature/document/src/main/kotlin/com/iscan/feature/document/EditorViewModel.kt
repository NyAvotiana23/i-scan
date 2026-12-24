package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.DraftRepository
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueRepository
import com.iscan.core.model.errorOrNull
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

        init {
            // What was typed meanwhile is more recent than what was read.
            viewModelScope.launch { draftStore.load(documentId).let { loaded -> drafts.update { loaded + it } } }
        }

        /** Starts typing, from the draft if there is one. [proposed] fills a new element. */
        fun open(
            target: EditTarget,
            proposed: String = "",
        ) {
            viewModelScope.launch {
                val initial = contents.observe(documentId).first()?.inputOf(target)
                if (initial == null) {
                    savedChannel.send(ContentMessage.Refused(CorrectionError.NotFound))
                    return@launch
                }
                val draft = drafts.value[target.draftKey]?.let { EditInput.fromDraft(it, target.hasName) }
                mutableState.value = EditorState(target, initial, initial)
                type(draft ?: initial.copy(value = initial.value.ifEmpty { proposed }))
            }
        }

        fun type(input: EditInput) {
            val editor = state.value ?: return
            mutableState.value = editor.copy(input = input, error = null)
            keepDraft(editor.target, input.takeIf { it != editor.initial })
            val field = editor.target.field ?: return
            checking?.cancel()
            checking =
                viewModelScope.launch {
                    val isDoubtful = values.isDoubtful(field, input.value)
                    mutableState.update { it?.copy(isDoubtful = isDoubtful) }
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
            val editor = state.value ?: return
            if (saving?.isActive == true) return
            saving =
                viewModelScope.launch {
                    val error = store(editor).errorOrNull()
                    if (error == null) {
                        discard(editor.target)
                        savedChannel.send(ContentMessage.Saved)
                    } else {
                        mutableState.update { it?.copy(error = error) }
                    }
                }
        }

        private suspend fun store(editor: EditorState): Outcome<Unit, CorrectionError> {
            val value = editor.input.value
            return when (val target = editor.target) {
                is EditTarget.Text -> {
                    storeText(target, value)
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

        private suspend fun storeText(
            target: EditTarget.Text,
            text: String,
        ): Outcome<Unit, CorrectionError> {
            val image = contents.observe(documentId).first()?.imageOf(target)
            return if (image == null) {
                Outcome.Failure(CorrectionError.NotFound)
            } else {
                contents.correctText(image.imageId, text)
            }
        }

        private suspend fun storeValue(
            id: ValueId,
            editor: EditorState,
        ): Outcome<Unit, CorrectionError> {
            if (editor.input.value.isBlank()) return Outcome.Failure(CorrectionError.EmptyValue)
            val name = editor.input.name
            val renaming =
                if (id is ValueId.Corrected && name != null && name != editor.initial.name) {
                    values.renameFreeField(documentId, id, name)
                } else {
                    Outcome.Success(Unit)
                }
            val isSameValue = editor.input.value == editor.initial.value
            return if (renaming is Outcome.Failure || isSameValue) {
                renaming
            } else {
                values.changeValue(documentId, id, editor.input.value)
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
                    mutableState.update { it?.copy(isDraftLost = isLost) }
                }
        }
    }

/** Field whose format can be checked. */
internal val EditTarget.field: FieldRef?
    get() =
        when (this) {
            is EditTarget.NewValue -> field
            is EditTarget.Value -> field
            else -> null
        }
