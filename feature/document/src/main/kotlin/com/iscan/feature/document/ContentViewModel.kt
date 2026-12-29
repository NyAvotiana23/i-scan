package com.iscan.feature.document

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iscan.core.model.ContentRepository
import com.iscan.core.model.CorrectionOutcome
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.ImageContent
import com.iscan.core.model.LineRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueRepository
import com.iscan.core.model.errorOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val STOP_DELAY_MS = 5_000L

/** Lines of the image on screen. */
internal data class ImageLines(
    val imageId: Long? = null,
    val lines: List<TextLine> = emptyList(),
    val selection: Set<LineRef> = emptySet(),
    /** Each line has its corrected text, and can be corrected alone. */
    val isEditable: Boolean = false,
    /** Lines whose text was typed by the user. */
    val manual: Set<LineRef> = emptySet(),
) {
    /** Chosen text, in reading order. */
    val selectedText: String
        get() = lines.filter(::isSelected).joinToString(" ") { it.text.trim() }

    fun isSelected(line: TextLine): Boolean = refOf(line) in selection

    fun refOf(line: TextLine): LineRef? = imageId?.let { LineRef(it, line.block, line.line) }

    /** What « Modifier » opens: the chosen line, or the whole [text] when there are several. */
    fun editTarget(text: EditTarget.Text): EditTarget {
        val index = lines.indexOfFirst(::isSelected)
        return if (isEditable && selection.size == 1 && index >= 0) EditTarget.Line(text, index) else text
    }

    /** Text of [image] with the chosen lines emptied, or null when the lines can no longer be told apart. */
    fun withoutSelection(image: ImageContent): String? {
        val texts = image.lineTexts?.takeIf { isEditable && it.size == lines.size } ?: return null
        return texts.mapIndexed { index, line -> if (isSelected(lines[index])) "" else line }.joinToString("\n")
    }

    /** The same lines with the corrections of the user. */
    fun corrected(content: DocumentContent?): ImageLines {
        val image = content?.images?.firstOrNull { it.imageId == imageId }
        // Lines and text come from two flows: during a new reading, they can be about different texts.
        val texts = image?.lineTexts?.takeIf { it.size == lines.size } ?: return this
        val original = image.originalText.orEmpty().split('\n')
        return copy(
            lines = lines.mapIndexed { index, line -> line.copy(text = texts[index]) },
            isEditable = true,
            manual =
                lines
                    .filterIndexed {
                        index,
                        _,
                        ->
                        texts[index] != original[index]
                    }.mapNotNullTo(HashSet(), ::refOf),
        )
    }
}

internal data class ContentState(
    /** Null while loading. */
    val content: DocumentContent? = null,
    val lines: ImageLines = ImageLines(),
)

/** Text and values of the document shown by [DocumentViewModel]. */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class ContentViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        private val contents: ContentRepository,
        private val values: ValueRepository,
    ) : ViewModel() {
        private val documentId: Long = checkNotNull(savedState[DOCUMENT_ID])
        private val shownImage = MutableStateFlow<Long?>(null)
        private val selection = MutableStateFlow<Set<LineRef>>(emptySet())
        private var lastLines = ImageLines()
        private val messageChannel = Channel<ContentMessage>(Channel.BUFFERED)
        val messages: Flow<ContentMessage> = messageChannel.receiveAsFlow()

        private val shownLines: Flow<ImageLines> =
            shownImage.flatMapLatest { id ->
                if (id ==
                    null
                ) {
                    flowOf(ImageLines())
                } else {
                    contents.observeLines(id).map { ImageLines(id, it) }.onEach(::follow)
                }
            }

        val state: StateFlow<ContentState> =
            combine(contents.observe(documentId), shownLines, selection) { content, lines, selected ->
                ContentState(content, lines.corrected(content).copy(selection = selected))
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), ContentState())

        /** After a new reading, a chosen line could designate another text. */
        private fun follow(lines: ImageLines) {
            if (lines.imageId == lastLines.imageId && lines != lastLines) clearSelection()
            lastLines = lines
        }

        /** Loads the lines of an image. A selection that is no longer visible would be confusing. */
        fun showImage(imageId: Long) {
            if (shownImage.value == imageId) return
            clearSelection()
            shownImage.value = imageId
        }

        fun toggle(line: LineRef) = selection.update { if (line in it) it - line else it + line }

        fun clearSelection() {
            selection.value = emptySet()
        }

        /** « Utiliser comme… » */
        fun useSelection(field: FieldRef) {
            val lines = selection.value
            viewModelScope.launch {
                val outcome = values.useLines(documentId, lines, field)
                if (outcome is Outcome.Success) clearSelection()
                messageChannel.send(outcome.toMessage())
            }
        }

        fun correct(correction: Correction) {
            viewModelScope.launch {
                val message = perform(correction)
                // The chosen lines were used up.
                if (correction == Correction.DeleteLines && message is ContentMessage.Saved) clearSelection()
                messageChannel.send(message)
            }
        }

        private suspend fun perform(correction: Correction): ContentMessage =
            when (correction) {
                is Correction.Confirm -> {
                    values.confirmValue(documentId, correction.id).toMessage()
                }

                is Correction.Remove -> {
                    values.removeValue(documentId, correction.id).toMessage()
                }

                is Correction.Restore -> {
                    values.restoreValue(documentId, correction.id).toMessage()
                }

                is Correction.ConfirmText -> {
                    contents.confirmText(correction.imageId).toMessage()
                }

                is Correction.RestoreText -> {
                    contents.restoreText(correction.imageId).toMessage()
                }

                Correction.RestoreLabel -> {
                    contents.setLabel(documentId, null).toMessage()
                }

                is Correction.Undo -> {
                    undo(correction)
                }

                is Correction.ConvertField -> {
                    convert(correction.name)
                }

                is Correction.RerunOcr -> {
                    rerun(correction.imageId)
                }

                is Correction.AddValue -> {
                    values.add(documentId, correction).toMessage()
                }

                Correction.DeleteLines -> {
                    contents.emptyChosenLines(state.value)?.toMessage() ?: ContentMessage.Unchanged
                }
            }

        private suspend fun undo(correction: Correction.Undo): ContentMessage =
            when (val outcome = contents.undo(documentId, correction.element)) {
                is Outcome.Success -> if (outcome.value) ContentMessage.Undone else ContentMessage.NothingToUndo
                is Outcome.Failure -> ContentMessage.Refused(outcome.error)
            }

        private suspend fun convert(name: String): ContentMessage =
            values.convertFreeField(documentId, name).errorOrNull()?.let(ContentMessage::FieldRefused)
                ?: ContentMessage.FieldCreated(name)

        private suspend fun rerun(imageId: Long): ContentMessage =
            contents.rerunOcr(setOf(imageId)).errorOrNull()?.let(ContentMessage::Refused) ?: ContentMessage.OcrStarted
    }

private suspend fun ValueRepository.add(
    documentId: Long,
    correction: Correction.AddValue,
): CorrectionOutcome = addValue(documentId, correction.partId, correction.field, correction.value)

/** Empties the chosen lines: the others keep their place on the image. Null when there is nothing to do. */
private suspend fun ContentRepository.emptyChosenLines(shown: ContentState): CorrectionOutcome? {
    val image = shown.content?.images?.firstOrNull { it.imageId == shown.lines.imageId } ?: return null
    return shown.lines.withoutSelection(image)?.let { correctText(image.imageId, it) }
}
