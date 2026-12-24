package com.iscan.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.DocumentError
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.StorageError
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val MAX_LISTED_DOCUMENTS = 5

// The interface is in French only, whatever the language of the phone.
private val DATE_FORMAT = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.FRENCH)

fun formatDate(date: ZonedDateTime): String = DATE_FORMAT.format(date)

/** Label of a document, or what explains that it has none yet. */
@Composable
fun documentLabel(
    label: String?,
    status: OcrStatus,
): String =
    label ?: stringResource(
        when (status) {
            OcrStatus.PENDING -> R.string.ui_label_pending
            OcrStatus.RUNNING -> R.string.ui_label_running
            OcrStatus.DONE, OcrStatus.NO_TEXT -> R.string.ui_label_no_text
            OcrStatus.ERROR -> R.string.ui_label_error
        },
    )

/** Lists the first document codes and counts the others, so that the message stays readable. */
@Composable
fun documentCodes(codes: List<String>): String {
    val listed = codes.take(MAX_LISTED_DOCUMENTS).joinToString()
    val others = codes.size - MAX_LISTED_DOCUMENTS
    return if (others > 0) pluralStringResource(R.plurals.ui_documents_more, others, listed, others) else listed
}

/** Says what went wrong and what to do about it. */
@Composable
fun documentErrorMessage(error: DocumentError): String =
    when (error) {
        DocumentError.CategoryNotFound -> stringResource(R.string.ui_error_category_missing)
        DocumentError.NotFound -> stringResource(R.string.ui_error_document_missing)
        DocumentError.NoImage -> stringResource(R.string.ui_error_no_image)
        DocumentError.LastPart -> stringResource(R.string.ui_error_last_part)
        DocumentError.OrderOutdated -> stringResource(R.string.ui_error_order_outdated)
        is DocumentError.FaceLimitExceeded -> faceLimitMessage(error)
        is DocumentError.Storage -> stringResource(storageErrorText(error.cause))
    }

@Composable
private fun faceLimitMessage(error: DocumentError.FaceLimitExceeded): String =
    if (error.documents.isEmpty()) {
        pluralStringResource(R.plurals.ui_error_face_limit, error.limit, error.limit)
    } else {
        val codes = documentCodes(error.documents.map { it.code })
        pluralStringResource(R.plurals.ui_error_face_limit_documents, error.limit, error.limit, codes)
    }

private fun storageErrorText(error: StorageError): Int =
    when (error) {
        StorageError.NOT_ENOUGH_SPACE -> R.string.ui_error_no_space
        StorageError.UNREADABLE_IMAGE -> R.string.ui_error_unreadable
        StorageError.WRITE_FAILED -> R.string.ui_error_write
    }
