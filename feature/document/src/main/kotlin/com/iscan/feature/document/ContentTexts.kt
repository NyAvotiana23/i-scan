package com.iscan.feature.document

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.CorrectionError
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldValues
import com.iscan.core.ui.customFieldErrorMessage
import com.iscan.core.ui.label
import com.iscan.core.ui.storageErrorText
import com.iscan.core.ui.R as UiR

@Composable
internal fun FieldValues.title(): String = customName ?: fieldTitle(field)

/** [sheet] gives the names of the personal fields. */
@Composable
internal fun fieldTitle(
    field: FieldRef,
    sheet: FieldSheet? = null,
): String =
    when (field) {
        FieldRef.Company -> {
            stringResource(UiR.string.ui_field_company)
        }

        is FieldRef.BuiltIn -> {
            stringResource(field.type.label)
        }

        is FieldRef.Custom -> {
            sheet?.fields?.firstOrNull { it.field == field }?.customName
                ?: stringResource(R.string.document_custom_field)
        }

        is FieldRef.Free -> {
            field.name
        }
    }

@Composable
internal fun correctionErrorMessage(error: CorrectionError): String =
    stringResource(
        when (error) {
            CorrectionError.NotFound -> R.string.document_correction_missing
            CorrectionError.EmptyValue -> R.string.document_correction_empty_value
            CorrectionError.EmptyName -> R.string.document_correction_empty_name
            CorrectionError.LabelFollowsCompany -> R.string.document_correction_label
            is CorrectionError.Storage -> storageErrorText(error.cause)
        },
    )

@Composable
internal fun ContentMessage.text(): String =
    when (this) {
        is ContentMessage.Saved -> stringResource(R.string.document_saved)
        ContentMessage.Unchanged -> stringResource(R.string.document_unchanged)
        ContentMessage.Undone -> stringResource(R.string.document_undone)
        ContentMessage.NothingToUndo -> stringResource(R.string.document_nothing_to_undo)
        ContentMessage.OcrStarted -> stringResource(R.string.document_ocr_started)
        is ContentMessage.FieldCreated -> stringResource(R.string.document_field_created, name)
        is ContentMessage.Refused -> correctionErrorMessage(error)
        is ContentMessage.FieldRefused -> customFieldErrorMessage(error)
    }
