package com.iscan.feature.document

import com.iscan.core.model.Document
import com.iscan.core.model.Part
import com.iscan.core.model.ScanImage

/** One screen of the pager. A face or page has several when it did not fit in one photo. */
internal data class Slide(
    val part: Part,
    val image: ScanImage,
)

internal fun Document.slides(): List<Slide> = parts.flatMap { part -> part.images.map { Slide(part, it) } }
