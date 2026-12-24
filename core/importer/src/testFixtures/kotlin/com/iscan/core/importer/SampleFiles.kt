package com.iscan.core.importer

import com.iscan.core.model.ImageUri

fun sampleImage(name: String): ImportFile =
    ImportFile(ImageUri("content://test/$name"), name, ImportFormat.JPEG, sizeBytes = 1, sha256 = "hash of $name")

fun samplePdf(
    name: String,
    pageCount: Int,
): ImportFile = sampleImage(name).copy(format = ImportFormat.PDF, pageCount = pageCount)
