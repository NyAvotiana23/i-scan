package com.iscan.feature.export

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.iscan.core.model.Category
import com.iscan.core.model.ExportColumn.Provided
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportError
import com.iscan.core.model.PresetError
import com.iscan.core.model.PresetOptions
import com.iscan.core.model.Prompt
import com.iscan.core.model.PromptError
import java.text.NumberFormat
import java.util.Locale

private const val KILO = 1_000.0
private const val MEGA = 1_000_000.0
private const val GIGA = 1_000_000_000.0

// The interface is in French only, whatever the language of the phone.
@Composable
internal fun formatSize(bytes: Long): String {
    val number = NumberFormat.getNumberInstance(Locale.FRENCH)
    val (unit, value) =
        when {
            bytes >= GIGA -> R.string.export_size_gb to bytes / GIGA
            bytes >= MEGA -> R.string.export_size_mb to bytes / MEGA
            else -> R.string.export_size_kb to (bytes / KILO).coerceAtLeast(1.0)
        }
    number.maximumFractionDigits = if (unit == R.string.export_size_kb) 0 else 1
    return stringResource(unit, number.format(value))
}

@get:StringRes
internal val ExportContent.title: Int
    get() =
        when (this) {
            ExportContent.FULL_ZIP -> R.string.export_content_full
            ExportContent.ZIP_WITHOUT_IMAGES -> R.string.export_content_light
            ExportContent.CSV -> R.string.export_content_csv
            ExportContent.TXT -> R.string.export_content_txt
        }

@get:StringRes
internal val ExportContent.help: Int
    get() =
        when (this) {
            ExportContent.FULL_ZIP -> R.string.export_content_full_help
            ExportContent.ZIP_WITHOUT_IMAGES -> R.string.export_content_light_help
            ExportContent.CSV -> R.string.export_content_csv_help
            ExportContent.TXT -> R.string.export_content_txt_help
        }

@get:StringRes
internal val ExportError.message: Int
    get() =
        when (this) {
            ExportError.NO_DOCUMENT -> R.string.export_error_no_document
            ExportError.NOT_ENOUGH_SPACE -> R.string.export_error_space
            ExportError.WRITE_FAILED -> R.string.export_error_write
            ExportError.FILES_LOST -> R.string.export_error_lost
        }

@get:StringRes
internal val PresetError.message: Int
    get() =
        when (this) {
            PresetError.NOT_FOUND -> R.string.export_error_not_found
            PresetError.NAME_BLANK -> R.string.export_error_name_blank
            PresetError.NAME_TAKEN -> R.string.export_error_name_taken
            PresetError.NOT_SAVED -> R.string.export_error_not_saved
        }

@get:StringRes
internal val PromptError.message: Int
    get() =
        when (this) {
            PromptError.NOT_FOUND -> R.string.export_error_not_found
            PromptError.NAME_BLANK -> R.string.export_error_name_blank
            PromptError.NAME_TAKEN -> R.string.export_error_name_taken
            PromptError.TEXT_BLANK -> R.string.export_error_text_blank
            PromptError.BUILT_IN -> R.string.export_error_built_in
            PromptError.NOT_SAVED -> R.string.export_error_not_saved
        }

/** The first line of a prompt tells it apart from the others. */
@Composable
internal fun promptHelp(prompt: Prompt): String =
    if (prompt.isBuiltIn) {
        stringResource(R.string.export_prompt_provided)
    } else {
        prompt.text
            .trim()
            .lineSequence()
            .first()
    }

/** Such as `Flyer, Livre de salon · ZIP complet · lots de 25`. */
@Composable
internal fun presetSummary(
    options: PresetOptions,
    categories: List<Category>,
): String {
    val names = categories.filter { it.id in options.categoryIds.orEmpty() }.joinToString { it.settings.name }
    val scope =
        when {
            options.categoryIds == null -> stringResource(R.string.export_all_categories)
            names.isEmpty() -> stringResource(R.string.export_deleted_categories)
            else -> names
        }
    val lots = options.documentsPerLot?.let { stringResource(R.string.export_lots_of, it) }
    return listOfNotNull(scope, stringResource(options.content.title), lots).joinToString(" · ")
}

@get:StringRes
internal val Provided.title: Int
    get() = COLUMN_TITLES.getValue(this)

private val COLUMN_TITLES =
    mapOf(
        Provided.DOCUMENT_ID to R.string.export_column_document_id,
        Provided.CATEGORY to R.string.export_column_category,
        Provided.NUMBER to R.string.export_column_number,
        Provided.ADDED_ON to R.string.export_column_added_on,
        Provided.SOURCE to R.string.export_column_source,
        Provided.LABEL to R.string.export_column_label,
        Provided.COMPANY to R.string.export_column_company,
        Provided.PART to R.string.export_column_part,
        Provided.EMAILS to R.string.export_column_emails,
        Provided.PHONES to R.string.export_column_phones,
        Provided.WEBSITES to R.string.export_column_websites,
        Provided.SIRET to R.string.export_column_siret,
        Provided.SIREN to R.string.export_column_siren,
        Provided.VAT to R.string.export_column_vat,
        Provided.ADDRESSES to R.string.export_column_addresses,
        Provided.SOCIAL_NETWORKS to R.string.export_column_social,
        Provided.CODES to R.string.export_column_codes,
        Provided.FREE_FIELDS to R.string.export_column_free_fields,
        Provided.FACE_TEXTS to R.string.export_column_face_texts,
        Provided.PAGE_TEXT to R.string.export_column_page_text,
        Provided.CORRECTED to R.string.export_column_corrected,
        Provided.OCR_STATUS to R.string.export_column_ocr_status,
        Provided.PATH to R.string.export_column_path,
    )
