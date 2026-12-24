package com.iscan.core.importer

private const val JPEG_SIGNATURE = "\u00FF\u00D8\u00FF"
private const val PNG_SIGNATURE = "\u0089PNG\r\n\u001A\n"
private const val PDF_SIGNATURE = "%PDF-"
private const val WEBP_BRAND_OFFSET = 8
private const val BOX_TYPE_OFFSET = 4
private const val MAJOR_BRAND_OFFSET = 8
private const val COMPATIBLE_BRANDS_OFFSET = 16
private const val BRAND_LENGTH = 4
private val HEIC_BRANDS = setOf("heic", "heix", "heim", "heis", "hevc", "hevx")

/** Returns the format announced by the first bytes of a file, or null when it cannot be imported. */
internal fun detectFormat(header: ByteArray): ImportFormat? {
    // One character per byte, so that signatures can be compared as text.
    val text = String(header, Charsets.ISO_8859_1)
    return when {
        text.startsWith(JPEG_SIGNATURE) -> ImportFormat.JPEG
        text.startsWith(PNG_SIGNATURE) -> ImportFormat.PNG
        text.startsWith("RIFF") && text.startsWith("WEBP", WEBP_BRAND_OFFSET) -> ImportFormat.WEBP
        isHeic(text) -> ImportFormat.HEIC
        PDF_SIGNATURE in text -> ImportFormat.PDF
        else -> null
    }
}

/** HEIC shares its container with AVIF and MP4: only the brands tell them apart. */
private fun isHeic(text: String): Boolean {
    if (!text.startsWith("ftyp", BOX_TYPE_OFFSET) || text.length < COMPATIBLE_BRANDS_OFFSET) return false
    val boxLength = text.take(BOX_TYPE_OFFSET).fold(0) { length, byte -> (length shl Byte.SIZE_BITS) or byte.code }
    val brands =
        text.substring(MAJOR_BRAND_OFFSET, MAJOR_BRAND_OFFSET + BRAND_LENGTH) +
            text.substring(COMPATIBLE_BRANDS_OFFSET, boxLength.coerceIn(COMPATIBLE_BRANDS_OFFSET, text.length))
    return brands.chunked(BRAND_LENGTH).any { it in HEIC_BRANDS }
}
