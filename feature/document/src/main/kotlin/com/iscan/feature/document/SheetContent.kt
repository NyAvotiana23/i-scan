package com.iscan.feature.document

import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldValue
import com.iscan.core.model.ImageContent

internal val DocumentContent.images: List<ImageContent>
    get() = parts.flatMap { it.images }

internal val FieldSheet.allValues: List<FieldValue>
    get() = companies + (fields + freeFields).flatMap { it.values }

/** Values shown with a face or page: those of the document in faces, those of the page in pages. */
internal fun DocumentContent.sheetOf(partId: Long): FieldSheet? =
    sheets.firstOrNull { it.partId == partId || it.partId == null }
