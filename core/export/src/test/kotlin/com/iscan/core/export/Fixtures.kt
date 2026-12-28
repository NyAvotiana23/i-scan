package com.iscan.core.export

import com.iscan.core.model.CategorySettings
import com.iscan.core.model.CustomField
import com.iscan.core.model.CustomFieldDefinition
import com.iscan.core.model.DetectedCode
import com.iscan.core.model.DocumentSource
import com.iscan.core.model.ExportContent
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.model.OcrStatus
import com.iscan.core.model.Organization
import com.iscan.core.model.ValueOrigin
import java.io.ByteArrayInputStream
import java.time.OffsetDateTime

internal val STAND = CustomField(1, "Stand", "stand", CustomFieldDefinition.Keywords(listOf("stand")))
internal val STAND_FIELD = FieldRef.Custom(STAND.id)
internal val EMAIL = FieldRef.BuiltIn(FieldType.EMAIL)
internal val PHONE = FieldRef.BuiltIn(FieldType.PHONE)
internal val WEBSITE = FieldRef.BuiltIn(FieldType.WEBSITE)
internal val SIRET = FieldRef.BuiltIn(FieldType.SIRET)
internal val ADDED_AT = OffsetDateTime.parse("2026-12-05T14:32:10+01:00")
internal val FLYERS = CategorySettings("Flyer", Organization.FACES, "flyer", "flyers", maxFaces = 2)
internal val BOOKS = CategorySettings("Livre de salon", Organization.PAGES, "livre", "livres")

/** The image of the example in section 7 of the specification. */
internal val BAKERY_IMAGE =
    ExportImage(
        number = 1,
        fileName = "20261205_flyer-001_boulangerie-martin_face-1_image-1.jpg",
        source = DocumentSource.SCAN,
        widthPx = 2100,
        heightPx = 2970,
        ocr =
            ExportOcr(
                status = OcrStatus.DONE,
                engine = "mlkit-text-recognition-v2",
                processedAt = OffsetDateTime.parse("2026-12-05T14:32:12+01:00"),
                firstLine = "Boulangerie Martin",
                text = "Boulangerie Martin\n01 23 45 67 89",
                blocks = listOf(ExportBlock("Boulangerie Martin", 0.97f, 0.10f, 0.08f, 0.55f, 0.06f)),
            ),
        codes = listOf(DetectedCode("QR_CODE", "https://exemple.fr")),
        open = { ByteArrayInputStream("jpeg-1".toByteArray()) },
    )

/** What the rules found on it. */
internal val BAKERY_FIELDS =
    mapOf(
        PHONE to listOf("01 23 45 67 89"),
        WEBSITE to listOf("https://exemple.fr"),
        STAND_FIELD to listOf("B12"),
    )

internal val BAKERY =
    ExportDocument(
        id = "flyer-001",
        category = FLYERS,
        number = 1,
        name = "20261205_flyer-001_boulangerie-martin",
        label = "boulangerie-martin",
        source = DocumentSource.SCAN,
        addedAt = ADDED_AT,
        parts = listOf(ExportPart(1, listOf(BAKERY_IMAGE), "Recto", BAKERY_FIELDS)),
        edits = ExportEdits(companies = listOf(ExportCompany("Boulangerie Martin", ValueOrigin.OCR, toVerify = true))),
        tags = listOf("Clients", "Salons › Lyon"),
    )

internal fun image(
    name: String,
    text: String?,
    status: OcrStatus = OcrStatus.DONE,
) = ExportImage(
    number = 1,
    fileName = "$name.jpg",
    source = DocumentSource.SCAN,
    widthPx = 10,
    heightPx = 10,
    ocr = ExportOcr(status, text = text),
    open = { ByteArrayInputStream(name.toByteArray()) },
)

internal fun flyer(
    number: Int,
    text: String = "Texte $number",
) = BAKERY.copy(
    id = "flyer-$number",
    number = number,
    name = "20261205_flyer-$number",
    parts = listOf(ExportPart(1, listOf(image("flyer-${number}_face-1", text)))),
    edits = ExportEdits(),
)

internal fun book() =
    ExportDocument(
        id = "livre-001",
        category = BOOKS,
        number = 1,
        name = "20261205_livre-001_salon",
        label = "salon",
        source = DocumentSource.IMPORT,
        addedAt = ADDED_AT,
        parts =
            listOf(
                ExportPart(
                    number = 1,
                    images = listOf(image("livre_page-001", "Page une")),
                    edits =
                        ExportEdits(
                            companies = listOf(company("Alpha"), company("Beta")),
                            freeFields = listOf(ExportFreeField("Hall", "4")),
                            modifiedAt = ADDED_AT,
                        ),
                ),
                ExportPart(2, listOf(image("livre_page-002", null, OcrStatus.NO_TEXT))),
            ),
    )

internal fun company(name: String) = ExportCompany(name, ValueOrigin.MANUAL, toVerify = false)

internal fun request(
    content: ExportContent = ExportContent.FULL_ZIP,
    customFields: List<CustomField> = emptyList(),
    documentsPerLot: Int? = null,
) = ExportRequest(
    content = content,
    exportedAt = ADDED_AT,
    filters = ExportFilters("tout"),
    prompt = "Le prompt",
    customFields = customFields,
    documentsPerLot = documentsPerLot,
)

internal fun summary(
    documentCount: Int,
    imageCount: Int = documentCount,
) = ExportSummary(documentCount, maxFaces = 2, imageCount = imageCount, imageBytes = 0, textBytes = 0)
