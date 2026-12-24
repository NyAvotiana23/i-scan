package com.iscan.core.export

import java.io.ByteArrayInputStream
import java.time.OffsetDateTime

internal val STAND = ExportCustomField("stand", "Stand")
internal val ADDED_AT = OffsetDateTime.parse("2026-12-05T14:32:10+01:00")
internal val FLYERS = ExportCategory("Flyer", "flyer", "flyers", ExportOrganization.FACES, maxFaces = 2)
internal val BOOKS = ExportCategory("Livre de salon", "livre", "livres", ExportOrganization.PAGES, maxFaces = null)

/** The image of the example in section 7 of the specification. */
internal val BAKERY_IMAGE =
    ExportImage(
        number = 1,
        fileName = "20261205_flyer-001_boulangerie-martin_face-1_image-1.jpg",
        source = ExportSource.SCAN,
        widthPx = 2100,
        heightPx = 2970,
        ocr =
            ExportOcr(
                status = ExportOcrStatus.TERMINE,
                engine = "mlkit-text-recognition-v2",
                processedAt = OffsetDateTime.parse("2026-12-05T14:32:12+01:00"),
                firstLine = "Boulangerie Martin",
                text = "Boulangerie Martin\n01 23 45 67 89",
                blocks = listOf(ExportBlock("Boulangerie Martin", 0.97f, 0.10f, 0.08f, 0.55f, 0.06f)),
            ),
        codes = listOf(ExportCode("QR_CODE", "https://exemple.fr")),
        fields =
            mapOf(
                ExportField.PHONES to listOf("01 23 45 67 89"),
                ExportField.SITES to listOf("https://exemple.fr"),
            ),
        customFields = mapOf("stand" to listOf("B12")),
        open = { ByteArrayInputStream("jpeg-1".toByteArray()) },
    )

internal val BAKERY =
    ExportDocument(
        id = "flyer-001",
        category = FLYERS,
        number = 1,
        name = "20261205_flyer-001_boulangerie-martin",
        label = "boulangerie-martin",
        source = ExportSource.SCAN,
        addedAt = ADDED_AT,
        parts = listOf(ExportPart(1, listOf(BAKERY_IMAGE), "Recto")),
        edits = ExportEdits(companies = listOf(ExportCompany("Boulangerie Martin", ExportOrigin.OCR, toVerify = true))),
    )

internal fun image(
    name: String,
    text: String?,
    status: ExportOcrStatus = ExportOcrStatus.TERMINE,
) = ExportImage(
    number = 1,
    fileName = "$name.jpg",
    source = ExportSource.SCAN,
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
        source = ExportSource.IMPORT,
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
                ExportPart(2, listOf(image("livre_page-002", null, ExportOcrStatus.SANS_TEXTE))),
            ),
    )

internal fun company(name: String) = ExportCompany(name, ExportOrigin.MANUEL, toVerify = false)

internal fun request(
    content: ExportContent = ExportContent.FULL_ZIP,
    customFields: List<ExportCustomField> = emptyList(),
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
