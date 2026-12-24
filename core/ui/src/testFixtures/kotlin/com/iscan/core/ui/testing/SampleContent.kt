package com.iscan.core.ui.testing

import com.iscan.core.model.Document
import com.iscan.core.model.DocumentContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldSheet
import com.iscan.core.model.FieldType
import com.iscan.core.model.FieldValues
import com.iscan.core.model.ImageContent
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.PartContent
import com.iscan.core.model.RelativeBox
import com.iscan.core.model.TextLine
import com.iscan.core.model.ValueId
import com.iscan.core.model.ValueOrigin

/** Evenly spaced lines, from the top of the image. */
fun sampleLines(vararg texts: String): List<TextLine> =
    texts.mapIndexed { index, text ->
        TextLine(
            block = 0,
            line = index,
            text = text,
            confidence = null,
            box = RelativeBox(x = 0.1f, y = 0.1f + 0.2f * index, width = 0.8f, height = 0.05f),
        )
    }

/** Every image of the document has been read and gave [text]. The company is proposed from its first line. */
fun sampleContent(
    document: Document,
    text: String,
): DocumentContent {
    val isInFaces = document.category.settings.organization == Organization.FACES
    val phone =
        FieldValues(
            FieldRef.BuiltIn(FieldType.PHONE),
            customName = null,
            values =
                listOf(
                    sampleValue(
                        "01 23 45 67 89",
                        ValueId.Automatic(null, FieldRef.BuiltIn(FieldType.PHONE), "p", "01 23 45 67 89"),
                    ),
                ),
        )
    val sheet =
        FieldSheet(
            partId = null,
            companies = emptyList(),
            fields = listOf(phone, FieldValues(FieldRef.BuiltIn(FieldType.EMAIL), null, emptyList())),
            freeFields = emptyList(),
            removed = emptyList(),
        )
    val label = text.lines().first()
    val company =
        sampleValue(label, ValueId.Automatic(null, FieldRef.Company, "", label), ValueOrigin.OCR, needsReview = true)
    return DocumentContent(
        documentId = document.id,
        label = label,
        isLabelManual = false,
        parts =
            document.parts.map { part ->
                PartContent(part.id, part.position, part.images.map { readImage(it.id, text) })
            },
        sheets =
            if (isInFaces) {
                listOf(
                    sheet.copy(companies = listOf(company)),
                )
            } else {
                document.parts.map { sheet.copy(partId = it.id) }
            },
        canUndo = false,
        correctedAt = null,
    )
}

private fun readImage(
    imageId: Long,
    text: String,
) = ImageContent(
    imageId = imageId,
    status = OcrStatus.DONE,
    originalText = text,
    correctedText = null,
    needsReview = false,
    codes = emptyList(),
)
