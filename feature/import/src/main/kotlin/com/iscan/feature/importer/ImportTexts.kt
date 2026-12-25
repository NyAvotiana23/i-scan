package com.iscan.feature.importer

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iscan.core.importer.FailedFile
import com.iscan.core.importer.Grouping
import com.iscan.core.importer.ImportError
import com.iscan.core.importer.ImportFormat
import com.iscan.core.importer.SourcePage
import com.iscan.core.model.Category
import com.iscan.core.model.Organization
import com.iscan.core.ui.HelpText

/** Says what went wrong and what to do about it. */
@get:StringRes
internal val ImportError.text: Int
    get() =
        when (this) {
            ImportError.UNSUPPORTED_FORMAT -> R.string.import_error_format
            ImportError.UNREADABLE -> R.string.import_error_unreadable
            ImportError.PDF_PROTECTED -> R.string.import_error_pdf_protected
            ImportError.PDF_DAMAGED -> R.string.import_error_pdf_damaged
            ImportError.HEIC_UNSUPPORTED -> R.string.import_error_heic
            ImportError.NOT_ENOUGH_MEMORY -> R.string.import_error_memory
            ImportError.NOT_ENOUGH_SPACE -> R.string.import_error_space
            ImportError.WRITE_FAILED -> R.string.import_error_write
            ImportError.CATEGORY_CHANGED -> R.string.import_error_category
            ImportError.DOCUMENT_INCOMPLETE -> R.string.import_error_document
            ImportError.INTERRUPTED -> R.string.import_error_interrupted
        }

@Composable
internal fun FailedFileRow(file: FailedFile) {
    Column(
        modifier =
            Modifier
                .semantics(mergeDescendants = true) {}
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(file.name, style = MaterialTheme.typography.bodyLarge)
        HelpText(stringResource(file.error.text))
    }
}

@Composable
internal fun groupingName(grouping: Grouping): String =
    when (grouping) {
        Grouping.OneFilePerDocument -> {
            stringResource(R.string.import_group_file)
        }

        is Grouping.ImagesPerDocument -> {
            pluralStringResource(R.plurals.import_group_images_count, grouping.count, grouping.count)
        }

        Grouping.AllInOneDocument -> {
            stringResource(R.string.import_group_all)
        }
    }

/** Such as `2 faces` or `12 pages`. */
@Composable
internal fun partCount(
    count: Int,
    category: Category,
): String {
    val isBook = category.settings.organization == Organization.PAGES
    return pluralStringResource(if (isBook) R.plurals.import_pages else R.plurals.import_faces, count, count)
}

@Composable
internal fun pageName(page: SourcePage): String =
    if (page.file.format == ImportFormat.PDF) {
        stringResource(R.string.import_pdf_page, page.file.name, page.index + 1)
    } else {
        page.file.name
    }
