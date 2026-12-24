package com.iscan.core.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.CustomFieldError
import com.iscan.core.model.FieldType

@get:StringRes
val FieldType.label: Int
    get() =
        when (this) {
            FieldType.EMAIL -> R.string.ui_field_email
            FieldType.PHONE -> R.string.ui_field_phone
            FieldType.WEBSITE -> R.string.ui_field_website
            FieldType.SIRET -> R.string.ui_field_siret
            FieldType.SIREN -> R.string.ui_field_siren
            FieldType.VAT -> R.string.ui_field_vat
            FieldType.ADDRESS -> R.string.ui_field_address
            FieldType.SOCIAL -> R.string.ui_field_social
        }

/** Says why a personal field was refused and what to do about it. */
@Composable
fun customFieldErrorMessage(error: CustomFieldError): String =
    when (error) {
        CustomFieldError.NotFound -> {
            stringResource(R.string.ui_custom_field_missing)
        }

        CustomFieldError.NameBlank -> {
            stringResource(R.string.ui_custom_field_name_blank)
        }

        CustomFieldError.NameTaken -> {
            stringResource(R.string.ui_custom_field_name_taken)
        }

        CustomFieldError.NoKeyword -> {
            stringResource(R.string.ui_custom_field_no_keyword)
        }

        CustomFieldError.EmptyExpression -> {
            stringResource(R.string.ui_custom_field_empty_expression)
        }

        CustomFieldError.ExpressionTooLong -> {
            stringResource(
                R.string.ui_custom_field_expression_too_long,
                CustomFieldDefinition.Expression.MAX_LENGTH,
            )
        }

        is CustomFieldError.InvalidExpression -> {
            stringResource(R.string.ui_custom_field_invalid_expression, error.detail)
        }

        is CustomFieldError.Storage -> {
            stringResource(storageErrorText(error.cause))
        }
    }
