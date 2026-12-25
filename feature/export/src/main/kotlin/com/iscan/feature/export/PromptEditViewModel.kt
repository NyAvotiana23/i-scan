package com.iscan.feature.export

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.Outcome
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptError
import com.iscan.core.model.PromptRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val PROMPT_ID = "promptId"
private const val COPY_OF = "copyOf"
private const val NAME = "name"
private const val TYPED_NAME = "typedName"
private const val TYPED_TEXT = "typedText"

internal data class PromptEditState(
    val isLoading: Boolean = true,
    val name: String = "",
    val text: String = "",
    /** The prompt being modified, or null for a new one. */
    val prompt: Prompt? = null,
    val error: PromptError? = null,
    val initialName: String = "",
    val initialText: String = "",
    /** Saved: the screen must close. */
    val isDone: Boolean = false,
) {
    val isChanged: Boolean
        get() = name != initialName || text != initialText

    val canRestore: Boolean
        get() = prompt?.originalText != null && prompt.originalText != text
}

@HiltViewModel
internal class PromptEditViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val repository: PromptRepository,
    ) : ViewModel() {
        private val promptId: Long? = savedState[PROMPT_ID]
        private val mutableState = MutableStateFlow(PromptEditState())
        val state = mutableState.asStateFlow()
        private var saving: Job? = null

        init {
            viewModelScope.launch { load() }
        }

        fun rename(name: String) {
            savedState[TYPED_NAME] = name
            mutableState.update { it.copy(name = name, error = null) }
        }

        fun write(text: String) {
            savedState[TYPED_TEXT] = text
            mutableState.update { it.copy(text = text, error = null) }
        }

        /** Only fills the field: the user still has to save, and can leave to keep the current text. */
        fun restoreOriginal() {
            state.value.prompt
                ?.originalText
                ?.let(::write)
        }

        fun save() {
            if (saving?.isActive == true) return
            val form = state.value
            saving =
                viewModelScope.launch {
                    val outcome =
                        if (promptId == null) {
                            repository.create(form.name, form.text)
                        } else {
                            repository.update(promptId, form.name, form.text)
                        }
                    mutableState.update {
                        when (outcome) {
                            is Outcome.Success -> it.copy(isDone = true)
                            is Outcome.Failure -> it.copy(error = outcome.error)
                        }
                    }
                }
        }

        fun dismissError() {
            mutableState.update { it.copy(error = null) }
        }

        private suspend fun load() {
            val prompts = repository.prompts.first()
            val current = prompts.find { it.id == promptId }
            val source = current ?: prompts.find { it.id == savedState.get<Long>(COPY_OF) }
            val name = current?.name ?: savedState[NAME] ?: ""
            val text = source?.text.orEmpty()
            mutableState.value =
                PromptEditState(
                    isLoading = false,
                    name = savedState[TYPED_NAME] ?: name,
                    text = savedState[TYPED_TEXT] ?: text,
                    initialName = name,
                    initialText = text,
                    prompt = current,
                    error = if (promptId != null && current == null) PromptError.NOT_FOUND else null,
                )
        }
    }
