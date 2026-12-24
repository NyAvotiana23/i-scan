package com.iscan.feature.category

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.CategoryError
import com.iscan.core.ui.documentCodes
import com.iscan.core.ui.storageErrorText

/** Field to correct, or null when the refusal is not about a text field. */
internal val CategoryError.field: CategoryField?
    get() =
        when (this) {
            CategoryError.NameBlank, CategoryError.NameTaken -> CategoryField.NAME
            CategoryError.PrefixInvalid, CategoryError.PrefixTaken -> CategoryField.PREFIX
            CategoryError.FolderInvalid, CategoryError.FolderTaken -> CategoryField.FOLDER
            else -> null
        }

@Composable
internal fun CategoryEditState.errorOf(field: CategoryField): String? =
    error?.takeIf { it.field == field }?.let { categoryErrorMessage(it, emptyList()) }

/** Says why the change was refused and what to do about it. */
@Composable
internal fun categoryErrorMessage(
    error: CategoryError,
    blockingDocuments: List<String>,
): String =
    when (error) {
        is CategoryError.MaxFacesOutOfRange -> rangeMessage(error.allowed)
        is CategoryError.PagesPerSessionOutOfRange -> rangeMessage(error.allowed)
        is CategoryError.FaceLimitExceeded -> faceLimitMessage(error)
        is CategoryError.Storage -> stringResource(storageErrorText(error.cause))
        is CategoryError.NotEmpty -> stringResource(R.string.category_error_not_empty, documentCodes(blockingDocuments))
        else -> stringResource(simpleErrorText(error))
    }

private fun simpleErrorText(error: CategoryError): Int =
    when (error) {
        CategoryError.NameBlank -> R.string.category_error_name_blank
        CategoryError.NameTaken -> R.string.category_error_name_taken
        CategoryError.PrefixInvalid, CategoryError.FolderInvalid -> R.string.category_error_identifier_invalid
        CategoryError.PrefixTaken -> R.string.category_error_prefix_taken
        CategoryError.FolderTaken -> R.string.category_error_folder_taken
        CategoryError.IdentityFrozen -> R.string.category_error_frozen
        CategoryError.PendingScans -> R.string.category_error_pending_scans
        CategoryError.BuiltIn -> R.string.category_error_built_in
        else -> R.string.category_error_missing
    }

@Composable
private fun rangeMessage(allowed: IntRange): String =
    stringResource(R.string.category_error_range, allowed.first, allowed.last)

@Composable
private fun faceLimitMessage(error: CategoryError.FaceLimitExceeded): String =
    pluralStringResource(
        R.plurals.category_error_face_limit,
        error.limit,
        error.limit,
        documentCodes(error.documents.map { it.code }),
    )

/** Text fields that can show an error of their own. */
internal enum class CategoryField { NAME, PREFIX, FOLDER }
