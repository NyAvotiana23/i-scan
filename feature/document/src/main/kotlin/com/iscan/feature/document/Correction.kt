package com.iscan.feature.document

import com.iscan.core.model.CorrectedElement
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.CorrectionOutcome
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.Outcome
import com.iscan.core.model.ValueId

/** A change made in one tap, without typing anything. */
internal sealed interface Correction {
    data class Confirm(
        val id: ValueId,
    ) : Correction

    data class Remove(
        val id: ValueId,
    ) : Correction

    data class Restore(
        val id: ValueId.Corrected,
    ) : Correction

    data class ConfirmText(
        val imageId: Long,
    ) : Correction

    data class RestoreText(
        val imageId: Long,
    ) : Correction

    data object RestoreLabel : Correction

    /** Cancels the last change of [element], or of the whole document. */
    data class Undo(
        val element: CorrectedElement? = null,
    ) : Correction

    /** Makes a free field available in every document. */
    data class ConvertField(
        val name: String,
    ) : Correction

    data class RerunOcr(
        val imageId: Long,
    ) : Correction

    /** Empties the chosen lines. */
    data object DeleteLines : Correction

    /** A value typed nowhere: made from the chosen lines, for example. */
    data class AddValue(
        val partId: Long,
        val field: FieldRef,
        val value: String,
    ) : Correction
}

/** Said to the user once, at the bottom of the screen. */
internal sealed interface ContentMessage {
    /** The change can be cancelled from the message. */
    data class Saved(
        val action: CorrectedElement.Action,
    ) : ContentMessage

    data object Unchanged : ContentMessage

    data object Undone : ContentMessage

    data object NothingToUndo : ContentMessage

    data object OcrStarted : ContentMessage

    data class FieldCreated(
        val name: String,
    ) : ContentMessage

    data class Refused(
        val error: CorrectionError,
    ) : ContentMessage

    data class FieldRefused(
        val error: CustomFieldError,
    ) : ContentMessage
}

internal fun CorrectionOutcome.toMessage(): ContentMessage =
    when (this) {
        is Outcome.Success -> value?.let(ContentMessage::Saved) ?: ContentMessage.Unchanged
        is Outcome.Failure -> ContentMessage.Refused(error)
    }
